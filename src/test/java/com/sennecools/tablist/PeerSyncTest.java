package com.sennecools.tablist;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class PeerSyncTest {

    private static final PeerSnapshot.Player ALEX =
            new PeerSnapshot.Player(UUID.fromString("00000000-0000-0000-0000-000000000001"), "Alex", 12);
    private static final PeerSnapshot.Player SAM =
            new PeerSnapshot.Player(UUID.fromString("00000000-0000-0000-0000-000000000002"), "Sam", 3);

    private final Deque<AutoCloseable> resources = new ArrayDeque<>();
    private final HttpClient http = HttpClient.newHttpClient();

    @AfterEach
    void closeResources() throws Exception {
        while (!resources.isEmpty()) {
            resources.pop().close();
        }
        http.shutdownNow();
    }

    @Test
    void servesPublishedPlayersAsJson() throws Exception {
        int port = freePort();
        PeerSync sync = serve("Survival \"é\"", port, "");
        sync.publish(List.of(ALEX));
        awaitListening(port);

        HttpResponse<String> response = get(port, "/players", null);

        assertEquals(200, response.statusCode());
        assertEquals("application/json; charset=utf-8", response.headers().firstValue("Content-Type").orElseThrow());
        JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
        assertEquals("Survival \"é\"", json.get("serverName").getAsString());
        assertEquals("TAG", json.get("serverTag").getAsString());
        JsonObject player = json.getAsJsonArray("players").get(0).getAsJsonObject();
        assertEquals(ALEX.uuid().toString(), player.get("uuid").getAsString());
        assertEquals("Alex", player.get("name").getAsString());
        assertEquals(12, player.get("level").getAsInt());
    }

    @Test
    void playerDetailsRoundTripBetweenPeers() throws Exception {
        PeerSnapshot.Player signed = new PeerSnapshot.Player(ALEX.uuid(), "Alex", 12,
                "dGV4dHVyZQ==", "c2lnbmF0dXJl+/=", "\u00A7x\u00A7f\u00A7f\u00A70\u00A70\u00A70\u00A70<Ädmin>", 345);
        PeerSnapshot.Player unsigned = new PeerSnapshot.Player(SAM.uuid(), "Sam", 3, "dGV4dHVyZQ==", null, "", 0);
        int port = freePort();
        serve("Creative", port, "").publish(List.of(signed, unsigned));

        PeerSync poller = poll("", port);

        await(() -> poller.snapshots().get(0).players().equals(List.of(signed, unsigned)));
    }

    @Test
    void rankTiersRoundTripBetweenPeers() throws Exception {
        PeerSnapshot.Player owner = new PeerSnapshot.Player(ALEX.uuid(), "Alex", 12, null, null, "", 0, 0);
        PeerSnapshot.Player inferium = new PeerSnapshot.Player(SAM.uuid(), "Sam", 3, null, null, "", 0, 8);
        int port = freePort();
        serve("Creative", port, "").publish(List.of(owner, inferium));

        PeerSync poller = poll("", port);

        await(() -> poller.snapshots().get(0).players().equals(List.of(owner, inferium)));
    }

    @Test
    void omitsAbsentTextureFieldsFromJson() throws Exception {
        int port = freePort();
        serve("Survival", port, "").publish(List.of(ALEX));
        awaitListening(port);

        JsonObject player = JsonParser.parseString(get(port, "/players", null).body()).getAsJsonObject()
                .getAsJsonArray("players").get(0).getAsJsonObject();

        assertFalse(player.has("textureValue"));
        assertFalse(player.has("textureSignature"));
        assertEquals("", player.get("prefix").getAsString());
        assertEquals(0, player.get("playtimeHours").getAsInt());
    }

    @Test
    void acceptsPlayersFromOlderAndNewerPeers() throws Exception {
        String player = "{\"uuid\":\"" + ALEX.uuid() + "\",\"name\":\"Alex\",\"level\":12%s}";
        String body = "{\"serverName\":\"Other\",\"serverTag\":\"O\",\"players\":[" + player + "]}";
        int older = fakePeer(new AtomicReference<>(body.formatted("")));
        int newer = fakePeer(new AtomicReference<>(body.formatted(",\"prefix\":null,\"future\":{\"a\":1}")));

        PeerSync poller = poll("", older, newer);

        PeerSnapshot expected = new PeerSnapshot("Other", "O", List.of(ALEX));
        await(() -> poller.snapshots().equals(List.of(expected, expected)));
    }

    @Test
    void rejectsOtherPathsAndMethods() throws Exception {
        int port = freePort();
        serve("Survival", port, "");
        awaitListening(port);

        assertEquals(404, get(port, "/", null).statusCode());
        assertEquals(404, get(port, "/players/extra", null).statusCode());
        HttpRequest post = HttpRequest.newBuilder(uri(port, "/players"))
                .POST(HttpRequest.BodyPublishers.ofString("x")).build();
        assertEquals(405, http.send(post, HttpResponse.BodyHandlers.discarding()).statusCode());
    }

    @Test
    void requiresMatchingBearerTokenWhenConfigured() throws Exception {
        int port = freePort();
        serve("Survival", port, "secret");
        awaitListening(port);

        assertEquals(401, get(port, "/players", null).statusCode());
        assertEquals(401, get(port, "/players", "Bearer wrong").statusCode());
        assertEquals(401, get(port, "/players", "secret").statusCode());
        assertEquals(200, get(port, "/players", "Bearer secret").statusCode());
    }

    @Test
    void listensOnLoopbackAddressOnly() throws Exception {
        int port = freePort();
        serve("Survival", port, "");
        awaitListening(port);

        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.2:" + port + "/players"))
                .timeout(Duration.ofSeconds(2)).build();
        assertThrows(IOException.class, () -> http.send(request, HttpResponse.BodyHandlers.discarding()));
    }

    @Test
    void peerAppearsClearsWhenOfflineAndRecovers() throws Exception {
        int port = freePort();
        PeerSync remote = serve("Creative", port, "secret");
        remote.publish(List.of(ALEX));
        PeerSync poller = poll("secret", port);
        await(() -> poller.snapshots().equals(List.of(new PeerSnapshot("Creative", "TAG", List.of(ALEX)))));

        remote.publish(List.of(ALEX, SAM));
        await(() -> poller.snapshots().get(0).players().equals(List.of(ALEX, SAM)));

        remote.close();
        await(() -> poller.snapshots().isEmpty());

        serve("Creative", port, "secret").publish(List.of(SAM));
        await(() -> poller.snapshots().equals(List.of(new PeerSnapshot("Creative", "TAG", List.of(SAM)))));
    }

    @Test
    void failingPeersDoNotHideHealthyPeersAndOrderIsKept() throws Exception {
        int first = freePort();
        int second = freePort();
        int denied = freePort();
        serve("First", first, "secret");
        serve("Second", second, "secret");
        serve("Denied", denied, "other");
        int invalid = fakePeer(new AtomicReference<>("{\"serverName\":\"Broken\"}"));

        PeerSync poller = poll("secret", denied, invalid, second, freePort(), first);

        await(() -> poller.snapshots().size() == 2);
        Thread.sleep(1200);
        assertEquals(List.of("Second", "First"), poller.snapshots().stream().map(PeerSnapshot::serverName).toList());
    }

    @Test
    void stalledPeerClearsAndRecovers() throws Exception {
        String body = "{\"serverName\":\"Slow\",\"serverTag\":\"S\",\"players\":[]}";
        AtomicReference<String> response = new AtomicReference<>(body);
        PeerSync poller = poll("", fakePeer(response));
        await(() -> poller.snapshots().size() == 1);

        response.set(null);
        await(() -> poller.snapshots().isEmpty());

        response.set(body);
        await(() -> poller.snapshots().size() == 1);
    }

    @Test
    void rapidReloadKeepsThePortAndServesTheLatestInstance() throws Exception {
        int port = freePort();
        PeerSync current = serve("Reload 0", port, "");
        awaitListening(port);
        for (int i = 1; i <= 25; i++) {
            current.close();
            current = serve("Reload " + i, port, "");
        }
        await(() -> get(port, "/players", null).body().contains("\"Reload 25\""));

        current.close();
        assertEquals(List.of(), current.snapshots());
        await(() -> !isListening(port));
    }

    @Test
    void bindsOnceAnOccupiedPortIsReleased() throws Exception {
        int port;
        try (ServerSocket blocker = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            port = blocker.getLocalPort();
            serve("Survival", port, "");
            Thread.sleep(300);
        }
        awaitListening(port);
        assertEquals(200, get(port, "/players", null).statusCode());
    }

    private PeerSync serve(String name, int port, String token) {
        return track(new PeerSync(new PeerConfig(name, "TAG", port, List.of(), token, 1)));
    }

    private PeerSync poll(String token, int... peerPorts) throws IOException {
        List<String> peers = IntStream.of(peerPorts).mapToObj(port -> uri(port, "/players").toString()).toList();
        return track(new PeerSync(new PeerConfig("Local", "TAG", freePort(), peers, token, 1)));
    }

    private <T extends AutoCloseable> T track(T resource) {
        resources.push(resource);
        return resource;
    }

    /** Serves the current value; a null value sends headers and then stalls the body. */
    private int fakePeer(AtomicReference<String> response) throws IOException {
        CountDownLatch stopped = new CountDownLatch(1);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(task -> Thread.ofVirtual().start(task));
        server.createContext("/players", exchange -> {
            try (exchange) {
                String body = response.get();
                if (body == null) {
                    exchange.sendResponseHeaders(200, 100);
                    exchange.getResponseBody().flush();
                    stopped.await();
                    return;
                }
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        server.start();
        resources.push(() -> {
            stopped.countDown();
            server.stop(0);
        });
        return server.getAddress().getPort();
    }

    private HttpResponse<String> get(int port, String path, String authorization) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(uri(port, path)).timeout(Duration.ofSeconds(2));
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static URI uri(int port, String path) {
        return URI.create("http://127.0.0.1:" + port + path);
    }

    private void awaitListening(int port) throws Exception {
        await(() -> isListening(port));
    }

    private boolean isListening(int port) throws Exception {
        try {
            get(port, "/players", null);
            return true;
        } catch (ConnectException e) {
            return false;
        }
    }

    private static void await(Callable<Boolean> condition) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (true) {
            try {
                if (condition.call()) {
                    return;
                }
            } catch (IOException | IndexOutOfBoundsException e) {
                // Connections and snapshots can disappear while a server restarts.
            }
            assertTrue(System.nanoTime() < deadline, "condition not met in time");
            Thread.sleep(20);
        }
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            return socket.getLocalPort();
        }
    }
}

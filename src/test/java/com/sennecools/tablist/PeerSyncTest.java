package com.sennecools.tablist;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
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
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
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

    @Test
    void changesReachThePeerLongBeforeTheNextPoll() throws Exception {
        int port = freePort();
        PeerSync remote = serve("Creative", port, "secret");
        remote.publish(List.of(ALEX));
        PeerSync poller = pollEvery(60, "secret", port);
        await(() -> poller.snapshots().size() == 1);

        for (int level = 1; level <= 8; level++) {
            List<PeerSnapshot.Player> players = List.of(new PeerSnapshot.Player(ALEX.uuid(), "Alex", level), SAM);
            long published = System.nanoTime();
            remote.publish(players);
            await(() -> poller.snapshots().get(0).players().equals(players));
            assertTrue(millisSince(published) < 500, "change took " + millisSince(published) + " ms");
        }
    }

    @Test
    void idlePeersSendNoBodiesAndKeepTheSameSnapshot() throws Exception {
        int port = freePort();
        PeerSync remote = serve("Creative", port, "secret");
        remote.publish(List.of(ALEX, SAM));
        awaitListening(port);
        List<Exchanged> traffic = new CopyOnWriteArrayList<>();
        PeerSync poller = poll("secret", relay(port, traffic));
        await(() -> traffic.stream().anyMatch(exchanged -> exchanged.status() == 304));
        PeerSnapshot snapshot = poller.snapshots().get(0);
        traffic.clear();

        for (int i = 0; i < 50; i++) {
            remote.publish(new ArrayList<>(List.of(ALEX, SAM)));
            Thread.sleep(50);
        }

        assertTrue(traffic.size() <= 4, traffic.size() + " requests while idle");
        assertFalse(traffic.isEmpty());
        assertTrue(traffic.stream().allMatch(new Exchanged(304, 0)::equals), traffic.toString());
        assertSame(snapshot, poller.snapshots().get(0));
    }

    @Test
    void holdsAConditionalRequestUntilThePlayersChange() throws Exception {
        int port = freePort();
        PeerSync sync = serve("Survival", port, "");
        sync.publish(List.of(ALEX));
        awaitListening(port);
        String tag = tagOf(get(port, "/players", null));

        CompletableFuture<HttpResponse<String>> held = getHeld(port, tag, 5, null);
        Thread.sleep(300);
        assertFalse(held.isDone());
        sync.publish(List.of(SAM));

        HttpResponse<String> changed = held.get(500, TimeUnit.MILLISECONDS);
        assertEquals(200, changed.statusCode());
        assertTrue(changed.body().contains("\"Sam\""));
        assertNotEquals(tag, tagOf(changed));
    }

    @Test
    void answersNotModifiedAfterTheRequestedWait() throws Exception {
        int port = freePort();
        serve("Survival", port, "").publish(List.of(ALEX));
        awaitListening(port);
        String tag = tagOf(get(port, "/players", null));

        long sent = System.nanoTime();
        HttpResponse<String> unchanged = getHeld(port, tag, 1, null).get(3, TimeUnit.SECONDS);

        assertTrue(millisSince(sent) >= 900, "held for only " + millisSince(sent) + " ms");
        assertEquals(304, unchanged.statusCode());
        assertEquals("", unchanged.body());
        assertEquals(tag, tagOf(unchanged));
    }

    @Test
    void answersAtOnceWithoutAUsableWaitOrWithAnOutdatedTag() throws Exception {
        int port = freePort();
        serve("Survival", port, "").publish(List.of(ALEX));
        awaitListening(port);
        String tag = tagOf(get(port, "/players", null));

        for (String prefer : new String[]{null, "wait=0", "wait=-1", "wait=99999999999", "respond-async"}) {
            HttpRequest.Builder request = HttpRequest.newBuilder(uri(port, "/players")).header("If-None-Match", tag);
            if (prefer != null) {
                request.header("Prefer", prefer);
            }
            HttpResponse<String> response = http.sendAsync(request.build(), HttpResponse.BodyHandlers.ofString())
                    .get(500, TimeUnit.MILLISECONDS);
            assertEquals(304, response.statusCode());
            assertTrue(response.headers().firstValue("Preference-Applied").isEmpty());
        }
        assertEquals(200, getHeld(port, "\"outdated\"", 5, null).get(500, TimeUnit.MILLISECONDS).statusCode());
    }

    @Test
    void heldRequestsStillNeedTheToken() throws Exception {
        int port = freePort();
        serve("Survival", port, "secret");
        awaitListening(port);
        String tag = tagOf(get(port, "/players", "Bearer secret"));

        for (String authorization : new String[]{null, "Bearer wrong"}) {
            HttpResponse<String> denied = getHeld(port, tag, 5, authorization).get(500, TimeUnit.MILLISECONDS);
            assertEquals(401, denied.statusCode());
            assertTrue(denied.headers().firstValue("ETag").isEmpty());
        }
    }

    @Test
    void limitsHeldRequestsWithoutBlockingOtherPeers() throws Exception {
        int port = freePort();
        PeerSync sync = serve("Survival", port, "");
        awaitListening(port);
        String tag = tagOf(get(port, "/players", null));

        List<CompletableFuture<HttpResponse<String>>> requests = new ArrayList<>();
        for (int i = 0; i < PeerSync.MAX_HELD_REQUESTS + 4; i++) {
            requests.add(getHeld(port, tag, 5, null));
        }
        await(() -> requests.stream().filter(CompletableFuture::isDone).count() == 4);
        for (CompletableFuture<HttpResponse<String>> refused : requests.stream().filter(CompletableFuture::isDone).toList()) {
            assertEquals(304, refused.get().statusCode());
            assertTrue(refused.get().headers().firstValue("Preference-Applied").isEmpty());
        }
        long sent = System.nanoTime();
        assertEquals(200, get(port, "/players", null).statusCode());
        assertTrue(millisSince(sent) < 500);

        requests.removeIf(CompletableFuture::isDone);
        assertEquals(PeerSync.MAX_HELD_REQUESTS, requests.size());
        sync.publish(List.of(ALEX));
        for (CompletableFuture<HttpResponse<String>> held : requests) {
            assertEquals(200, held.get(1, TimeUnit.SECONDS).statusCode());
        }
    }

    @Test
    void peersThatCannotHoldRequestsArePolledAtTheConfiguredInterval() throws Exception {
        AtomicInteger olderRequests = new AtomicInteger();
        AtomicInteger taggingRequests = new AtomicInteger();
        int older = fakePeer(exchange -> {
            olderRequests.incrementAndGet();
            reply(exchange, 200, "{\"serverName\":\"Older\",\"serverTag\":\"O\",\"players\":[]}");
        });
        int tagging = fakePeer(exchange -> {
            boolean known = exchange.getRequestHeaders().containsKey("If-None-Match");
            taggingRequests.incrementAndGet();
            exchange.getResponseHeaders().set("ETag", "\"1\"");
            reply(exchange, known ? 304 : 200, "{\"serverName\":\"Tagging\",\"serverTag\":\"T\",\"players\":[]}");
        });

        PeerSync poller = poll("", older, tagging);
        await(() -> poller.snapshots().size() == 2);
        List<PeerSnapshot> snapshots = poller.snapshots();
        Thread.sleep(2500);

        assertTrue(olderRequests.get() >= 2 && olderRequests.get() <= 4, olderRequests + " requests");
        assertTrue(taggingRequests.get() >= 2 && taggingRequests.get() <= 4, taggingRequests + " requests");
        assertSame(snapshots.get(0), poller.snapshots().get(0));
        assertSame(snapshots.get(1), poller.snapshots().get(1));
    }

    @Test
    void endlesslyChangingPeerIsNotPolledInABusyLoop() throws Exception {
        AtomicInteger requests = new AtomicInteger();
        int port = fakePeer(exchange -> {
            exchange.getResponseHeaders().set("ETag", "\"" + requests.incrementAndGet() + "\"");
            exchange.getResponseHeaders().set("Preference-Applied", "wait=1");
            reply(exchange, 200, "{\"serverName\":\"Busy\",\"serverTag\":\"B\",\"players\":[]}");
        });
        PeerSync poller = poll("", port);
        await(() -> poller.snapshots().size() == 1);

        int before = requests.get();
        Thread.sleep(1000);

        assertTrue(requests.get() - before <= 11, (requests.get() - before) + " requests in a second");
    }

    @Test
    void unusableTagFallsBackToPolling() throws Exception {
        AtomicInteger requests = new AtomicInteger();
        int port = fakePeer(exchange -> {
            requests.incrementAndGet();
            exchange.getResponseHeaders().set("ETag", "\"" + "x".repeat(500) + "\"");
            exchange.getResponseHeaders().set("Preference-Applied", "wait=1");
            reply(exchange, exchange.getRequestHeaders().containsKey("If-None-Match") ? 400 : 200,
                    "{\"serverName\":\"Odd\",\"serverTag\":\"O\",\"players\":[]}");
        });
        PeerSync poller = poll("", port);

        await(() -> requests.get() >= 3);

        assertEquals(1, poller.snapshots().size());
    }

    @Test
    void reloadingPeerKeepsItsPlayersVisible() throws Exception {
        int port = freePort();
        PeerSync remote = serve("Creative", port, "");
        remote.publish(List.of(ALEX));
        PeerSync poller = pollEvery(60, "", port);
        await(() -> poller.snapshots().size() == 1);
        Thread.sleep(300);

        remote.close();
        await(() -> !isListening(port));
        for (int i = 0; i < 10; i++) {
            assertEquals(1, poller.snapshots().size());
            Thread.sleep(20);
        }
        PeerSync reloaded = serve("Creative", port, "");
        reloaded.publish(List.of(ALEX, SAM));

        await(() -> {
            assertEquals(1, poller.snapshots().size());
            return poller.snapshots().get(0).players().equals(List.of(ALEX, SAM));
        });
        long published = System.nanoTime();
        reloaded.publish(List.of(SAM));
        await(() -> poller.snapshots().get(0).players().equals(List.of(SAM)));
        assertTrue(millisSince(published) < 500);
    }

    @Test
    void stoppedPeerClearsLongBeforeTheNextPoll() throws Exception {
        int port = freePort();
        PeerSync remote = serve("Creative", port, "");
        PeerSync poller = pollEvery(60, "", port);
        await(() -> poller.snapshots().size() == 1);
        Thread.sleep(300);

        long stopped = System.nanoTime();
        remote.close();
        await(() -> poller.snapshots().isEmpty());

        assertTrue(millisSince(stopped) < 2000);
    }

    @Test
    void peerThatNeverAnswersAHeldRequestClears() throws Exception {
        AtomicBoolean conditional = new AtomicBoolean();
        CountDownLatch stopped = new CountDownLatch(1);
        int port = fakePeer(exchange -> {
            if (exchange.getRequestHeaders().containsKey("If-None-Match")) {
                conditional.set(true);
                awaitQuietly(stopped);
                return;
            }
            if (conditional.get()) {
                reply(exchange, 503, "");
                return;
            }
            exchange.getResponseHeaders().set("ETag", "\"1\"");
            exchange.getResponseHeaders().set("Preference-Applied", "wait=1");
            reply(exchange, 200, "{\"serverName\":\"Hung\",\"serverTag\":\"H\",\"players\":[]}");
        });
        resources.push(stopped::countDown);
        PeerSync poller = poll("", port);
        await(conditional::get);
        assertEquals(1, poller.snapshots().size());

        long asked = System.nanoTime();
        await(() -> poller.snapshots().isEmpty());

        assertTrue(millisSince(asked) < 4000, "stale for " + millisSince(asked) + " ms");
    }

    @Test
    void closingReleasesHeldRequestsAndThePort() throws Exception {
        int port = freePort();
        PeerSync sync = serve("Survival", port, "");
        awaitListening(port);
        CompletableFuture<HttpResponse<String>> held = getHeld(port, tagOf(get(port, "/players", null)), 5, null);
        Thread.sleep(200);
        assertFalse(held.isDone());

        sync.close();
        sync.publish(List.of(ALEX));

        ExecutionException failure = assertThrows(ExecutionException.class, () -> held.get(1, TimeUnit.SECONDS));
        assertInstanceOf(IOException.class, failure.getCause());
        await(() -> !isListening(port));
    }

    private PeerSync serve(String name, int port, String token) {
        return track(new PeerSync(new PeerConfig(name, "TAG", port, List.of(), token, 1)));
    }

    private PeerSync poll(String token, int... peerPorts) throws IOException {
        return pollEvery(1, token, peerPorts);
    }

    private PeerSync pollEvery(int seconds, String token, int... peerPorts) throws IOException {
        List<String> peers = IntStream.of(peerPorts).mapToObj(port -> uri(port, "/players").toString()).toList();
        return track(new PeerSync(new PeerConfig("Local", "TAG", freePort(), peers, token, seconds)));
    }

    private <T extends AutoCloseable> T track(T resource) {
        resources.push(resource);
        return resource;
    }

    /** Serves the current value; a null value sends headers and then stalls the body. */
    private int fakePeer(AtomicReference<String> response) throws IOException {
        CountDownLatch stopped = new CountDownLatch(1);
        int port = fakePeer(exchange -> {
            String body = response.get();
            if (body == null) {
                exchange.sendResponseHeaders(200, 100);
                exchange.getResponseBody().flush();
                awaitQuietly(stopped);
                return;
            }
            reply(exchange, 200, body);
        });
        resources.push(stopped::countDown);
        return port;
    }

    private int fakePeer(HttpHandler handler) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(task -> Thread.ofVirtual().start(task));
        server.createContext("/players", exchange -> {
            try (exchange) {
                handler.handle(exchange);
            }
        });
        server.start();
        resources.push(() -> server.stop(0));
        return server.getAddress().getPort();
    }

    /** Forwards to the real peer and records what went over the wire. */
    private int relay(int target, List<Exchanged> traffic) throws IOException {
        return fakePeer(exchange -> {
            HttpRequest.Builder request = HttpRequest.newBuilder(uri(target, "/players"));
            for (String name : List.of("Authorization", "If-None-Match", "Prefer")) {
                exchange.getRequestHeaders().getOrDefault(name, List.of()).forEach(value -> request.header(name, value));
            }
            HttpResponse<String> response = http.sendAsync(request.build(), HttpResponse.BodyHandlers.ofString()).join();
            for (String name : List.of("ETag", "Preference-Applied")) {
                response.headers().firstValue(name).ifPresent(value -> exchange.getResponseHeaders().set(name, value));
            }
            traffic.add(new Exchanged(response.statusCode(), response.body().length()));
            reply(exchange, response.statusCode(), response.body());
        });
    }

    private static void reply(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        boolean empty = status == 304 || bytes.length == 0;
        exchange.sendResponseHeaders(status, empty ? -1 : bytes.length);
        if (!empty) {
            exchange.getResponseBody().write(bytes);
        }
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private CompletableFuture<HttpResponse<String>> getHeld(int port, String tag, int waitSeconds, String authorization) {
        HttpRequest.Builder request = HttpRequest.newBuilder(uri(port, "/players"))
                .header("If-None-Match", tag).header("Prefer", "wait=" + waitSeconds);
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        return http.sendAsync(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String tagOf(HttpResponse<String> response) {
        return response.headers().firstValue("ETag").orElseThrow();
    }

    private static long millisSince(long nanos) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - nanos);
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

    private record Exchanged(int status, int bodyLength) {
    }
}

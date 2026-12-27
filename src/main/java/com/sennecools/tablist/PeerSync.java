package com.sennecools.tablist;

import com.google.gson.Gson;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class PeerSync implements AutoCloseable {

    private static final String PLAYERS_PATH = "/players";
    private static final long REQUEST_TIMEOUT_MILLIS = 2000;
    private static final long BIND_RETRY_MILLIS = 1000;
    private static final long RECONNECT_MILLIS = 500;
    private static final long MIN_REQUEST_GAP_MILLIS = 100;
    private static final int MAX_WAIT_SECONDS = 5;
    private static final int SERVER_THREADS = 4;
    static final int MAX_HELD_REQUESTS = 16;
    private static final Pattern WAIT = Pattern.compile("wait=([1-9][0-9]?)");
    private static final Pattern TAG = Pattern.compile("\"[!#-~]{1,64}\"");
    private static final Gson GSON = new Gson();

    // Shared by all instances so a reload releases the old port before the new instance binds it.
    private static final ScheduledExecutorService LIFECYCLE =
            Executors.newSingleThreadScheduledExecutor(task -> daemon(task, "TabList-PeerSync"));

    private final PeerConfig config;
    private final List<String> peers;
    private final Map<String, PeerSnapshot> online = new ConcurrentHashMap<>();
    private volatile Revision local;
    private volatile boolean closed;

    // Only touched on the LIFECYCLE thread.
    private HttpServer server;
    private ExecutorService serverExecutor;
    private HttpClient client;
    private boolean bindFailureLogged;
    private final Set<HttpExchange> held = new HashSet<>();

    public PeerSync(PeerConfig config) {
        this.config = config;
        this.peers = config.peers().stream().distinct().toList();
        this.local = new Revision(new PeerSnapshot(config.serverName(), config.serverTag(), List.of()));
        if (config.enabled()) {
            submit(this::start, 0);
        }
    }

    /** Hands changed players to waiting peers on another thread; equal players cost nothing. */
    public void publish(List<PeerSnapshot.Player> players) {
        if (players.equals(local.snapshot.players())) {
            return;
        }
        local = new Revision(new PeerSnapshot(config.serverName(), config.serverTag(), players));
        submit(this::answerHeld, 0);
    }

    /** Reachable peers in configured order. */
    public List<PeerSnapshot> snapshots() {
        return closed ? List.of() : peers.stream().map(online::get).filter(Objects::nonNull).toList();
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        LIFECYCLE.execute(this::stop);
    }

    private void start() {
        bind();
        if (peers.isEmpty()) {
            return;
        }
        client = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofMillis(REQUEST_TIMEOUT_MILLIS))
                .build();
        for (String peer : peers) {
            poll(peer, null);
        }
    }

    private void stop() {
        if (server != null) {
            server.stop(0);
            serverExecutor.shutdownNow();
        }
        if (client != null) {
            client.shutdownNow();
        }
        held.clear();
        online.clear();
    }

    private void bind() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", config.listenPort()), 0);
        } catch (IOException e) {
            if (!bindFailureLogged) {
                bindFailureLogged = true;
                Constants.LOGGER.warn("Tab list sync cannot listen on 127.0.0.1:{}; retrying ({})",
                        config.listenPort(), e.toString());
            }
            submit(this::bind, BIND_RETRY_MILLIS);
            return;
        }
        serverExecutor = Executors.newFixedThreadPool(SERVER_THREADS, task -> daemon(task, "TabList-PeerSync-HTTP"));
        server.setExecutor(serverExecutor);
        server.createContext(PLAYERS_PATH, this::handle);
        server.start();
    }

    private void handle(HttpExchange exchange) throws IOException {
        if (!exchange.getRequestURI().getPath().equals(PLAYERS_PATH)) {
            refuse(exchange, 404);
        } else if (!isAuthorized(exchange.getRequestHeaders().getFirst("Authorization"))) {
            exchange.getResponseHeaders().set("WWW-Authenticate", "Bearer");
            refuse(exchange, 401);
        } else if (!exchange.getRequestMethod().equals("GET")) {
            exchange.getResponseHeaders().set("Allow", "GET");
            refuse(exchange, 405);
        } else {
            Matcher wait = WAIT.matcher(Objects.requireNonNullElse(exchange.getRequestHeaders().getFirst("Prefer"), ""));
            if (!wait.matches()) {
                answer(exchange);
                return;
            }
            int seconds = Math.min(Integer.parseInt(wait.group(1)), MAX_WAIT_SECONDS);
            exchange.getResponseHeaders().set("Preference-Applied", "wait=" + seconds);
            if (knows(exchange, local)) {
                submit(() -> hold(exchange, seconds), 0);
            } else {
                answer(exchange);
            }
        }
    }

    private static void refuse(HttpExchange exchange, int status) throws IOException {
        try (exchange) {
            exchange.sendResponseHeaders(status, -1);
        }
    }

    private void answer(HttpExchange exchange) throws IOException {
        try (exchange) {
            Revision current = local;
            Headers headers = exchange.getResponseHeaders();
            headers.set("ETag", current.tag);
            if (knows(exchange, current)) {
                exchange.sendResponseHeaders(304, -1);
                return;
            }
            byte[] body = current.body();
            headers.set("Content-Type", "application/json; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
        }
    }

    private static boolean knows(HttpExchange exchange, Revision revision) {
        return revision.tag.equals(exchange.getRequestHeaders().getFirst("If-None-Match"));
    }

    // Holding and answerHeld share the LIFECYCLE thread, so a change published in between is never missed.
    private void hold(HttpExchange exchange, int seconds) {
        if (!knows(exchange, local)) {
            answerLater(exchange);
        } else if (held.size() >= MAX_HELD_REQUESTS) {
            exchange.getResponseHeaders().remove("Preference-Applied");
            answerLater(exchange);
        } else {
            held.add(exchange);
            submit(() -> {
                if (held.remove(exchange)) {
                    answerLater(exchange);
                }
            }, TimeUnit.SECONDS.toMillis(seconds));
        }
    }

    private void answerHeld() {
        held.forEach(this::answerLater);
        held.clear();
    }

    private void answerLater(HttpExchange exchange) {
        serverExecutor.execute(() -> {
            try {
                answer(exchange);
            } catch (IOException e) {
                Constants.LOGGER.debug("Tab list peer left before its answer: {}", e.toString());
            }
        });
    }

    private boolean isAuthorized(String header) {
        return config.syncToken().isEmpty() || header != null && MessageDigest.isEqual(
                header.getBytes(StandardCharsets.UTF_8), bearer().getBytes(StandardCharsets.UTF_8));
    }

    private String bearer() {
        return "Bearer " + config.syncToken();
    }

    private int waitSeconds() {
        return Math.min(config.pollIntervalSeconds(), MAX_WAIT_SECONDS);
    }

    private HttpRequest buildRequest(String peer, String knownTag) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(peer)).GET()
                .header("Prefer", "wait=" + waitSeconds());
        if (knownTag != null) {
            request.header("If-None-Match", knownTag);
        }
        if (!config.syncToken().isEmpty()) {
            request.header("Authorization", bearer());
        }
        return request.build();
    }

    private void poll(String peer, String knownTag) {
        long started = System.nanoTime();
        CompletableFuture<HttpResponse<String>> exchange =
                client.sendAsync(buildRequest(peer, knownTag), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        long waitMillis = knownTag == null ? 0 : TimeUnit.SECONDS.toMillis(waitSeconds());
        // HttpRequest.timeout stops at the headers; this deadline also covers a stalled body.
        exchange.copy().orTimeout(waitMillis + REQUEST_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
                .thenApply(response -> parse(response, knownTag))
                .whenComplete((reply, error) -> {
                    exchange.cancel(true);
                    // A reload drops the held connection, so ask once more before hiding the players.
                    if (knownTag != null && error != null && error.getCause() instanceof IOException) {
                        submit(() -> poll(peer, null), RECONNECT_MILLIS);
                        return;
                    }
                    update(peer, reply, error);
                    String tag = reply == null ? null : reply.tag();
                    long delay = reply != null && reply.holds()
                            ? Math.max(0, MIN_REQUEST_GAP_MILLIS - TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started))
                            : TimeUnit.SECONDS.toMillis(config.pollIntervalSeconds());
                    submit(() -> poll(peer, tag), delay);
                });
    }

    private static Reply parse(HttpResponse<String> response, String knownTag) {
        String tag = response.headers().firstValue("ETag").filter(value -> TAG.matcher(value).matches()).orElse(null);
        boolean holds = tag != null && response.headers().firstValue("Preference-Applied").isPresent();
        if (response.statusCode() == 304 && knownTag != null) {
            return new Reply(null, knownTag, holds);
        }
        if (response.statusCode() != 200) {
            throw new IllegalStateException("HTTP " + response.statusCode());
        }
        PeerSnapshot snapshot = GSON.fromJson(response.body(), PeerSnapshot.class);
        return new Reply(Objects.requireNonNull(snapshot, "empty response"), tag, holds);
    }

    private void update(String peer, Reply reply, Throwable error) {
        if (closed) {
            return;
        }
        if (error != null) {
            if (online.remove(peer) != null) {
                Constants.LOGGER.info("Tab list peer '{}' went offline", peer);
            }
            Constants.LOGGER.debug("Tab list peer '{}' poll failed: {}", peer, error.toString());
        } else if (reply.snapshot() != null && !reply.snapshot().equals(online.get(peer))
                && online.put(peer, reply.snapshot()) == null) {
            Constants.LOGGER.info("Tab list peer '{}' is online", peer);
        }
    }

    private void submit(Runnable task, long delayMillis) {
        LIFECYCLE.schedule(() -> {
            if (closed) {
                return;
            }
            try {
                task.run();
            } catch (RuntimeException | LinkageError e) {
                Constants.LOGGER.error("Tab list sync task failed", e);
            }
        }, delayMillis, TimeUnit.MILLISECONDS);
    }

    private static Thread daemon(Runnable task, String name) {
        Thread thread = new Thread(task, name);
        thread.setDaemon(true);
        return thread;
    }

    /** A null snapshot means nothing changed; holds is false for peers that need interval polling. */
    private record Reply(PeerSnapshot snapshot, String tag, boolean holds) {
    }

    private static final class Revision {

        private final PeerSnapshot snapshot;
        private final String tag = "\"" + UUID.randomUUID() + "\"";
        private byte[] body;

        private Revision(PeerSnapshot snapshot) {
            this.snapshot = snapshot;
        }

        private synchronized byte[] body() {
            if (body == null) {
                body = GSON.toJson(snapshot).getBytes(StandardCharsets.UTF_8);
            }
            return body;
        }
    }
}

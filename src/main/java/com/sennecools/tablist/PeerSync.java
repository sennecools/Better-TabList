package com.sennecools.tablist;

import com.google.gson.Gson;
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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public final class PeerSync implements AutoCloseable {

    private static final String PLAYERS_PATH = "/players";
    private static final long REQUEST_TIMEOUT_MILLIS = 2000;
    private static final long BIND_RETRY_MILLIS = 1000;
    private static final int SERVER_THREADS = 4;
    private static final Gson GSON = new Gson();

    // Shared by all instances so a reload releases the old port before the new instance binds it.
    private static final ScheduledExecutorService LIFECYCLE =
            Executors.newSingleThreadScheduledExecutor(task -> daemon(task, "TabList-PeerSync"));

    private final PeerConfig config;
    private final List<String> peers;
    private final Map<String, PeerSnapshot> online = new ConcurrentHashMap<>();
    private volatile PeerSnapshot local;
    private volatile boolean closed;

    // Only touched on the LIFECYCLE thread.
    private HttpServer server;
    private ExecutorService serverExecutor;
    private HttpClient client;
    private boolean bindFailureLogged;

    public PeerSync(PeerConfig config) {
        this.config = config;
        this.peers = config.peers().stream().distinct().toList();
        this.local = new PeerSnapshot(config.serverName(), config.serverTag(), List.of());
        if (config.enabled()) {
            submit(this::start, 0);
        }
    }

    public void publish(List<PeerSnapshot.Player> players) {
        local = new PeerSnapshot(config.serverName(), config.serverTag(), players);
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
            poll(peer, buildRequest(peer));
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
        try (exchange) {
            if (!exchange.getRequestURI().getPath().equals(PLAYERS_PATH)) {
                exchange.sendResponseHeaders(404, -1);
            } else if (!isAuthorized(exchange.getRequestHeaders().getFirst("Authorization"))) {
                exchange.getResponseHeaders().set("WWW-Authenticate", "Bearer");
                exchange.sendResponseHeaders(401, -1);
            } else if (!exchange.getRequestMethod().equals("GET")) {
                exchange.getResponseHeaders().set("Allow", "GET");
                exchange.sendResponseHeaders(405, -1);
            } else {
                byte[] body = GSON.toJson(local).getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        }
    }

    private boolean isAuthorized(String header) {
        return config.syncToken().isEmpty() || header != null && MessageDigest.isEqual(
                header.getBytes(StandardCharsets.UTF_8), bearer().getBytes(StandardCharsets.UTF_8));
    }

    private String bearer() {
        return "Bearer " + config.syncToken();
    }

    private HttpRequest buildRequest(String peer) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(peer)).GET();
        if (!config.syncToken().isEmpty()) {
            request.header("Authorization", bearer());
        }
        return request.build();
    }

    private void poll(String peer, HttpRequest request) {
        CompletableFuture<HttpResponse<String>> exchange =
                client.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        // HttpRequest.timeout stops at the headers; this deadline also covers a stalled body.
        exchange.copy().orTimeout(REQUEST_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
                .thenApply(PeerSync::parse)
                .whenComplete((snapshot, error) -> {
                    exchange.cancel(true);
                    update(peer, snapshot, error);
                    submit(() -> poll(peer, request), TimeUnit.SECONDS.toMillis(Math.max(1, config.pollIntervalSeconds())));
                });
    }

    private static PeerSnapshot parse(HttpResponse<String> response) {
        if (response.statusCode() != 200) {
            throw new IllegalStateException("HTTP " + response.statusCode());
        }
        return Objects.requireNonNull(GSON.fromJson(response.body(), PeerSnapshot.class), "empty response");
    }

    private void update(String peer, PeerSnapshot snapshot, Throwable error) {
        if (closed) {
            return;
        }
        if (error != null) {
            if (online.remove(peer) != null) {
                Constants.LOGGER.info("Tab list peer '{}' went offline", peer);
            }
            Constants.LOGGER.debug("Tab list peer '{}' poll failed: {}", peer, error.toString());
        } else if (online.put(peer, snapshot) == null) {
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
}

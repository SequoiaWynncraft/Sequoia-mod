package com.seqwawa.seq.managers;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seqwawa.seq.network.ApiClient;
import com.seqwawa.seq.network.TestApiClients;
import com.seqwawa.seq.session.Session;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

final class FakePartyFinderBackend implements AutoCloseable {

    record Request(String route, String authorization) {}

    final List<Request> requests = new CopyOnWriteArrayList<>();
    private final Map<String, String> bodies = new ConcurrentHashMap<>();
    private final Map<String, Supplier<CompletableFuture<String>>> routes = new ConcurrentHashMap<>();
    private final HttpServer server;

    FakePartyFinderBackend() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newCachedThreadPool(runnable -> {
            Thread thread = new Thread(runnable, "fake-party-finder-backend");
            thread.setDaemon(true);
            return thread;
        }));
        server.createContext("/", exchange -> {
            String route = exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath();
            bodies.put(route, new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            requests.add(new Request(route, exchange.getRequestHeaders().getFirst("Authorization")));
            Supplier<CompletableFuture<String>> answer = routes.get(route);
            String body = null;
            try {
                body = answer == null ? null : answer.get().get(10, TimeUnit.SECONDS);
            } catch (Exception ignored) {
            }
            if (body == null) {
                exchange.sendResponseHeaders(404, -1);
            } else {
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
            exchange.close();
        });
        server.start();
    }

    void answer(String route, String json) {
        routes.put(route, () -> CompletableFuture.completedFuture(json));
    }

    CompletableFuture<String> hold(String route) {
        CompletableFuture<String> reply = new CompletableFuture<>();
        routes.put(route, () -> reply);
        return reply;
    }

    void awaitRequest(String route) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (requests.stream().noneMatch(request -> request.route().equals(route))) {
            assertTrue(System.nanoTime() < deadline, "the backend never saw " + route);
            Thread.sleep(5);
        }
    }

    String body(String route) {
        return bodies.get(route);
    }

    boolean saw(String route) {
        return requests.stream().anyMatch(request -> request.route().equals(route));
    }

    ApiClient client(Session session) {
        return TestApiClients.at("http://127.0.0.1:" + server.getAddress().getPort()).forSession(session);
    }

    @Override
    public void close() {
        server.stop(0);
    }
}

package com.retriova.lab;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static com.retriova.lab.ConnectedModels.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.http.HttpStatus.TOO_MANY_REQUESTS;

class OutboundSafetyTest {
    @Test
    void railwayRefusesLocalModeAndPublicDemoDiscardsDeveloperTarget() {
        assertThatIllegalArgumentException().isThrownBy(() -> new ApprovedTargets(
                "http://sample-target.railway.internal:8081", "", "/health", "/orders", "POST", false, "railway"));
        var targets = new ApprovedTargets("http://sample-target.railway.internal:8081",
                "http://host.docker.internal:9090", "/health", "/orders", "POST", true, "railway");
        assertThat(targets.list()).extracting(ApprovedTarget::id).containsExactly(Target.SAMPLE);
    }

    @Test
    void rejectsNonLocalOriginsEncodedPathsAndUnsafeMethods() {
        for (var origin : new String[]{"http://169.254.169.254:8080", "http://mysql:3306", "http://localhost:8080?url=a",
                "http://localhost:8080/path", "http://localhost:8080@attacker.example", "http://[::1]:8080"}) {
            assertThatIllegalArgumentException().isThrownBy(() ->
                    new ApprovedTargets("http://localhost:8081", origin, "/health", "/orders", "POST"));
        }
        assertThatIllegalArgumentException().isThrownBy(() ->
                new ApprovedTargets("http://localhost:8081", "http://localhost:8082", "/health", "/%2e%2e", "POST"));
        assertThatIllegalArgumentException().isThrownBy(() ->
                new ApprovedTargets("http://localhost:8081", "http://localhost:8082", "/health", "/orders", "DELETE"));
    }

    @Test
    void blocksRedirectsCapsPayloadAndTimesOutStalledBodies() throws Exception {
        var reachedRedirect = new AtomicBoolean();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            server.setExecutor(executor);
            server.createContext("/redirect", exchange -> {
                exchange.getResponseHeaders().add("Location", "/private");
                exchange.sendResponseHeaders(302, -1);
                exchange.close();
            });
            server.createContext("/private", exchange -> {
                reachedRedirect.set(true);
                exchange.sendResponseHeaders(204, -1);
                exchange.close();
            });
            server.createContext("/large", exchange -> {
                exchange.sendResponseHeaders(200, 36_000);
                try (var body = exchange.getResponseBody()) { body.write(new byte[36_000]); }
            });
            server.createContext("/stall", exchange -> {
                exchange.sendResponseHeaders(200, 8);
                try (var body = exchange.getResponseBody()) {
                    body.write(1);
                    body.flush();
                    try { Thread.sleep(4500); } catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
                } catch (java.io.IOException ignored) { /* The client closed early. */ }
            });
            server.start();
            try {
                var transport = new TargetHttp();
                assertThat(transport.probe(target(server, "/redirect")).status()).isEqualTo(302);
                assertThat(reachedRedirect).isFalse();
                assertThat(transport.probe(target(server, "/large")).error()).isEqualTo("Response exceeded 32 KiB");
                assertThat(transport.probe(target(server, "/stall")).error()).isEqualTo("Request timed out");
            } finally {
                server.stop(0);
            }
        }
    }

    @Test
    void boundsConcurrentOperationsAndBurst() throws Exception {
        var budget = new OutboundBudget();
        var gate = new CountDownLatch(1);
        var started = new CountDownLatch(2);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var workers = java.util.stream.IntStream.range(0, 2).mapToObj(i -> pool.submit(() -> budget.execute(() -> {
                started.countDown();
                try { return gate.await(4, TimeUnit.SECONDS); }
                catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); return false; }
            }))).toList();
            try {
                assertThat(started.await(2, TimeUnit.SECONDS)).isTrue();
                assertThatThrownBy(() -> budget.execute(() -> true)).isInstanceOfSatisfying(ResponseStatusException.class,
                        error -> assertThat(error.getStatusCode()).isEqualTo(TOO_MANY_REQUESTS));
            } finally {
                gate.countDown();
            }
            for (var worker : workers) assertThat(worker.get()).isTrue();
        }
        for (int index = 0; index < 18; index++) assertThat(budget.execute(() -> true)).isTrue();
        assertThatThrownBy(() -> budget.execute(() -> true)).isInstanceOfSatisfying(ResponseStatusException.class,
                error -> assertThat(error.getStatusCode()).isEqualTo(TOO_MANY_REQUESTS));
    }

    private ApprovedTarget target(HttpServer server, String path) {
        return new ApprovedTarget(Target.LOCAL, "http://127.0.0.1:" + server.getAddress().getPort(), path, "/orders", "POST");
    }
}

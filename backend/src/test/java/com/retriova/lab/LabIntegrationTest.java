package com.retriova.lab;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import static com.retriova.lab.ApiModels.*;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class LabIntegrationTest {
    @Autowired TestRestTemplate http;
    @Autowired JdbcTemplate mysql;
    @Autowired TraceRepository mongo;
    final String workspace = UUID.randomUUID().toString();

    @AfterEach
    void clear() {
        assertThat(call(HttpMethod.DELETE, "/demo", workspace, null, null, Void.class).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
    }

    @ParameterizedTest
    @CsvSource({
        "NORMAL,PROTECTED,1,1,0", "SLOW,PROTECTED,1,1,0",
        "RESPONSE_LOST,PROTECTED,1,1,0", "RETRY,UNSAFE,2,2,0",
        "RETRY,PROTECTED,2,1,1", "DUPLICATE,UNSAFE,2,2,0", "DUPLICATE,PROTECTED,2,1,1"
    })
    void verifiesEachScenarioAgainstBothStores(Scenario scenario, Mode mode, int attempts, int count, int prevented) {
        var response = call(HttpMethod.POST, "/experiments", workspace, null,
                new Run(scenario, mode, "SIGNAL", 2), Result.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        var result = response.getBody();
        assertThat(result.state()).isEqualTo(State.PASSED);
        assertThat(result.attempts()).isEqualTo(attempts);
        assertThat(result.recordedOrders()).isEqualTo(count);
        assertThat(result.prevented()).isEqualTo(prevented);
        var ids = mysql.queryForList("SELECT id FROM demo_orders WHERE workspace=? AND experiment_id=? ORDER BY id",
                Long.class, workspace, result.id());
        assertThat(ids).hasSize(count);
        var detail = call(HttpMethod.GET, "/experiments/" + result.id(), workspace, null, null, Detail.class).getBody();
        assertThat(detail.orders()).extracting(Order::id).containsExactlyElementsOf(ids);
        var events = call(HttpMethod.GET, "/experiments/" + result.id() + "/timeline",
                workspace, null, null, Event[].class).getBody();
        assertThat(List.of(events)).containsExactlyElementsOf(mongo.findById(result.id()).orElseThrow().events());
        assertThat(events).filteredOn(event -> event.type().equals("COMMITTED"))
                .extracting(Event::orderId).containsExactlyInAnyOrderElementsOf(ids);
        if (scenario == Scenario.RETRY || scenario == Scenario.RESPONSE_LOST) {
            var committed = List.of(events).stream().filter(event -> event.type().equals("COMMITTED")).findFirst().orElseThrow();
            var timeout = List.of(events).stream().filter(event -> event.type().equals("RESPONSE_LOST")).findFirst().orElseThrow();
            assertThat(timeout.sequence()).isGreaterThan(committed.sequence());
            assertThat(timeout.orderId()).isEqualTo(committed.orderId());
            assertThat(timeout.status()).isEqualTo(504);
        }
        if (scenario == Scenario.SLOW) {
            assertThat(result.durationMs()).isGreaterThanOrEqualTo(1200);
        }
        var stats = call(HttpMethod.GET, "/dashboard", workspace, null, null, Stats.class).getBody();
        assertThat(stats).isEqualTo(new Stats(1, 1, 0, count - 1, prevented));
        assertThat(call(HttpMethod.GET, "/requests", workspace, null, null, RequestHistory[].class).getBody())
                .extracting(RequestHistory::experimentId).containsExactly(result.id());
    }

    @Test
    void checkoutCanTimeoutAfterCommitThenReplayAndRejectDifferentCart() {
        var key = UUID.randomUUID().toString();
        var cart = new Cart("ORBIT", 2);
        assertThat(call(HttpMethod.POST, "/orders?simulateTimeout=true", workspace, key, cart, ProblemDetail.class)
                .getStatusCode()).isEqualTo(HttpStatus.GATEWAY_TIMEOUT);
        var id = checkoutIds(workspace).getFirst();
        var replay = call(HttpMethod.POST, "/orders?simulateTimeout=true", workspace, key, cart, Order.class);
        assertThat(replay.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(replay.getBody()).isEqualTo(new Order(id, "ORBIT", 2, 10800, true));
        assertThat(call(HttpMethod.POST, "/orders", workspace, key, new Cart("ORBIT", 3), ProblemDetail.class)
                .getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(checkoutIds(workspace)).containsExactly(id);
    }

    @Test
    void checkoutConcurrentRequestsShareExactlyOneOrder() throws Exception {
        var barrier = new CyclicBarrier(8);
        var key = UUID.randomUUID().toString();
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var requests = java.util.stream.IntStream.range(0, 8).mapToObj(index -> pool.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                return call(HttpMethod.POST, "/orders", workspace, key, new Cart("RELAY", 1), Order.class);
            })).toList();
            int created = 0;
            for (var request : requests) {
                var response = request.get(20, TimeUnit.SECONDS);
                assertThat(response.getStatusCode()).isIn(HttpStatus.CREATED, HttpStatus.OK);
                if (response.getStatusCode() == HttpStatus.CREATED) created++;
                assertThat(response.getBody().id()).isEqualTo(checkoutIds(workspace).getFirst());
            }
            assertThat(created).isEqualTo(1);
            assertThat(checkoutIds(workspace)).hasSize(1);
        }
    }

    @Test
    void resetOnlyDeletesTheCallingWorkspaceAndValidationRejectsInvalidInput() {
        var other = UUID.randomUUID().toString();
        var request = new Run(Scenario.RETRY, Mode.UNSAFE, "SIGNAL", 1);
        var own = call(HttpMethod.POST, "/experiments", workspace, null, request, Result.class).getBody();
        var foreign = call(HttpMethod.POST, "/experiments", other, null, request, Result.class).getBody();
        try {
            assertThat(call(HttpMethod.GET, "/experiments/" + foreign.id(), workspace, null, null, ProblemDetail.class)
                    .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(call(HttpMethod.POST, "/experiments", workspace, null,
                    new Run(Scenario.NORMAL, Mode.PROTECTED, "SIGNAL", 0), ProblemDetail.class)
                    .getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(call(HttpMethod.GET, "/dashboard", "invalid", null, null, ProblemDetail.class)
                    .getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            clear();
            assertThat(mongo.findById(own.id())).isEmpty();
            assertThat(mongo.findById(foreign.id())).isPresent();
            assertThat(call(HttpMethod.GET, "/dashboard", workspace, null, null, Stats.class).getBody())
                    .isEqualTo(new Stats(0, 0, 0, 0, 0));
            assertThat(call(HttpMethod.GET, "/experiments/" + foreign.id(), other, null, null, Detail.class).getBody()
                    .orders()).hasSize(2);
        } finally {
            call(HttpMethod.DELETE, "/demo", other, null, null, Void.class);
        }
    }

    private List<Long> checkoutIds(String scope) {
        return mysql.queryForList("SELECT id FROM demo_orders WHERE workspace=? AND experiment_id IS NULL", Long.class, scope);
    }

    private <T> ResponseEntity<T> call(HttpMethod method, String path, String scope, String key, Object body, Class<T> type) {
        var headers = new HttpHeaders();
        headers.set("X-Lab-Workspace", scope);
        if (key != null) headers.set("Idempotency-Key", key);
        return http.exchange("/api" + path, method, new HttpEntity<>(body, headers), type);
    }
}

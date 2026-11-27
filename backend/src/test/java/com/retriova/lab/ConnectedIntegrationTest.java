package com.retriova.lab;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.*;
import static com.retriova.lab.ApiModels.*;
import static com.retriova.lab.ConnectedModels.*;
import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(named = "RETRIOVA_TEST_SAMPLE", matches = "true")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "RETRIOVA_LOCAL_ORIGIN=http://localhost:8081", "RETRIOVA_LOCAL_PROBE=/demo/products",
    "RETRIOVA_LOCAL_ENDPOINT=/demo/products", "RETRIOVA_LOCAL_METHOD=GET"
})
class ConnectedIntegrationTest {
    @Autowired TestRestTemplate http;
    @Autowired ConnectedRunRepository sql;
    @Autowired TraceRepository mongo;
    final TestRestTemplate target = new TestRestTemplate();
    final String workspace = UUID.randomUUID().toString();
    final String targetUrl = "http://localhost:8081/demo";

    @Test
    void runsEveryReferenceScenarioAndPersistsRealEvidence() {
        var app = call(HttpMethod.PUT, "/integrations/sample", workspace, null, Application.class).getBody();
        try {
            assertThat(call(HttpMethod.PUT, "/integrations/sample", workspace, null, Application.class).getBody().id())
                    .isEqualTo(app.id());
            var path = "/integrations/" + app.id();
            assertThat(call(HttpMethod.POST, path + "/connection", workspace, null, Application.class).getBody().connection())
                    .isEqualTo(Connection.CONNECTED);
            assertThat(call(HttpMethod.GET, path, UUID.randomUUID().toString(), null, ProblemDetail.class).getStatusCode())
                    .isEqualTo(HttpStatus.NOT_FOUND);
            var profiles = List.of(call(HttpMethod.GET, path + "/profiles", workspace, null, Profile[].class).getBody());
            for (var profile : profiles) {
                boolean unsafe = profile.path().endsWith("/unsafe");
                for (var scenario : unsafe ? List.of(Scenario.RETRY, Scenario.DUPLICATE) : List.of(Scenario.values())) {
                    var result = call(HttpMethod.POST, path + "/profiles/" + profile.id() + "/runs", workspace,
                            new Request(scenario), RunResult.class);
                    assertThat(result.getStatusCode()).isEqualTo(HttpStatus.CREATED);
                    var run = result.getBody();
                    boolean repeated = scenario == Scenario.RETRY || scenario == Scenario.DUPLICATE;
                    assertThat(run.execution()).isEqualTo(State.PASSED);
                    assertThat(run.verification()).isEqualTo(Conclusion.VERIFIED);
                    assertThat(run.attempts()).isEqualTo(repeated ? 2 : 1);
                    assertThat(run.verifiedRecords()).isEqualTo(unsafe && repeated ? 2 : 1);
                    assertThat(run.prevented()).isEqualTo(!unsafe && repeated ? 1 : 0);
                    assertThat(run.evidence().retryKey()).isNotBlank();
                    assertThat(run.evidence().requests()).extracting(Attempt::status).allMatch(status -> status == 200 || status == 201);
                    var targetRecords = target.exchange(targetUrl + "/verification/" + (unsafe ? "unsafe" : "protected"),
                            HttpMethod.GET, scoped(run.id(), null, null), Verification.class);
                    assertThat(targetRecords.getBody().orderIds()).isEqualTo(run.evidence().verifiedOrderIds());
                    assertThat(sql.get(workspace, run.id()).evidence()).isEqualTo(run.evidence());
                    assertThat(mongo.findByWorkspaceAndId(workspace, run.id()).orElseThrow().events())
                            .extracting(Event::type).contains("VERIFICATION", "OUTCOME");
                    if (scenario == Scenario.SLOW) assertThat(run.evidence().requests().getFirst().durationMs()).isGreaterThanOrEqualTo(1200);
                    if (scenario == Scenario.RETRY || scenario == Scenario.RESPONSE_LOST) {
                        assertThat(run.evidence().requests().getFirst().outcome()).isEqualTo("RESPONSE_LOST");
                    }
                }
            }
            var overview = call(HttpMethod.GET, "/connected-overview", workspace, null, Overview.class).getBody();
            assertThat(overview.connected()).isEqualTo(new Totals(7, 7, 0, 7, 0, 0, 2, 2));
            assertThat(call(HttpMethod.GET, "/connected-runs?limit=2&offset=1&integration=" + app.id(), workspace,
                    null, RunResult[].class).getBody()).hasSize(2);
            var run = sql.list(workspace, app.id(), 1, 0).getFirst();
            clear();
            assertThat(mongo.findByWorkspaceAndId(workspace, run.id())).isEmpty();
            assertThat(sql.list(workspace, app.id(), 25, 0)).isEmpty();
            assertThat(target.exchange(targetUrl + "/verification/" + run.mode().toLowerCase(java.util.Locale.ROOT),
                    HttpMethod.GET, scoped(run.id(), null, null), Verification.class).getBody().orderIds()).isEmpty();
        } finally {
            clear();
        }
    }

    @Test
    void rejectsUnapprovedInputsAndReportsUnknownRecordsForOrdinaryApp() {
        try {
            for (var hostile : List.of("http://169.254.169.254:8081", "http://localhost:3306", "http://localhost:8081@other.example")) {
                var denied = call(HttpMethod.POST, "/integrations", workspace, new Registration("Invalid", "", Target.LOCAL,
                        hostile), ProblemDetail.class);
                assertThat(denied.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            }
            var app = call(HttpMethod.POST, "/integrations", workspace, new Registration("Read-only target", "", Target.LOCAL,
                    "http://localhost:8081"), Application.class).getBody();
            var path = "/integrations/" + app.id();
            assertThat(call(HttpMethod.POST, path + "/connection", workspace, null, Application.class).getBody().connection())
                    .isEqualTo(Connection.CONNECTED);
            for (var rejected : List.of(
                    new ProfileInput("Traversal", "GET", "/demo/../verification", "", "", ""),
                    new ProfileInput("Query", "GET", "/demo/products?x=1", "", "", ""),
                    new ProfileInput("Absolute", "GET", "http://sample-target:8081/demo/products", "", "", ""),
                    new ProfileInput("Wrong method", "POST", "/demo/products", "{}", "", ""),
                    new ProfileInput("Invalid body", "GET", "/demo/products", "{}", "", ""))) {
                assertThat(call(HttpMethod.POST, path + "/profiles", workspace, rejected, ProblemDetail.class).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST);
            }
            var profile = call(HttpMethod.POST, path + "/profiles", workspace,
                    new ProfileInput("Catalog", "GET", "/demo/products", "", "test", ""), Profile.class).getBody();
            var runPath = path + "/profiles/" + profile.id() + "/runs";
            assertThat(call(HttpMethod.POST, runPath, workspace, new Request(Scenario.SLOW), ProblemDetail.class).getStatusCode())
                    .isEqualTo(HttpStatus.BAD_REQUEST);
            var run = call(HttpMethod.POST, runPath, workspace, new Request(Scenario.RETRY), RunResult.class).getBody();
            assertThat(run.execution()).isEqualTo(State.PASSED);
            assertThat(run.verification()).isEqualTo(Conclusion.UNVERIFIED);
            assertThat(run.verifiedRecords()).isNull();
            assertThat(run.evidence().sameResponse()).isTrue();
            assertThat(run.evidence().retryKey()).isNull();
            assertThat(call(HttpMethod.DELETE, path, workspace, null, Void.class).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
            assertThat(sql.get(workspace, run.id()).id()).isEqualTo(run.id());
        } finally {
            clear();
        }
    }

    @Test
    void referenceRejectsChangedPayloadForSameKeyAndScopesOrderReads() {
        var run = UUID.randomUUID().toString();
        var key = UUID.randomUUID().toString();
        try {
            var first = target.exchange(targetUrl + "/orders/protected", HttpMethod.POST, scoped(run, key,
                    new Cart("SIGNAL", 1)), Receipt.class);
            assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);
            var id = first.getBody().id();
            assertThat(target.exchange(targetUrl + "/orders/protected", HttpMethod.POST, scoped(run, key,
                    new Cart("SIGNAL", 2)), ProblemDetail.class).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(target.exchange(targetUrl + "/orders/id/" + id, HttpMethod.GET, scoped(run, null, null), Receipt.class)
                    .getBody().id()).isEqualTo(id);
            assertThat(target.exchange(targetUrl + "/orders/id/" + id, HttpMethod.GET, scoped(UUID.randomUUID().toString(),
                    null, null), ProblemDetail.class).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        } finally {
            assertThat(target.exchange(targetUrl + "/workspace", HttpMethod.DELETE, scoped(run, null, null), Void.class)
                    .getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        }
    }

    private void clear() {
        assertThat(call(HttpMethod.DELETE, "/demo", workspace, null, Void.class).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    }

    private HttpEntity<?> scoped(String run, String key, Object body) {
        var headers = new HttpHeaders();
        headers.set("X-Retriova-Workspace", workspace);
        headers.set("X-Retriova-Run", run);
        if (key != null) headers.set("Idempotency-Key", key);
        return new HttpEntity<>(body, headers);
    }

    private <T> ResponseEntity<T> call(HttpMethod method, String path, String space, Object body, Class<T> type) {
        var headers = new HttpHeaders();
        headers.set("X-Lab-Workspace", space);
        return http.exchange("/api" + path, method, new HttpEntity<>(body, headers), type);
    }

    record Receipt(long id) {}
    record Verification(List<Long> orderIds) {}
}

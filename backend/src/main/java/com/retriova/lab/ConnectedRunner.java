package com.retriova.lab;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import static com.retriova.lab.ApiModels.*;
import static com.retriova.lab.ConnectedModels.*;
import static org.springframework.http.HttpStatus.*;

@Service
class ConnectedRunner {
    private final IntegrationRepository configs;
    private final IntegrationService integrations;
    private final ConnectedRunRepository runs;
    private final TraceRepository traces;
    private final TargetHttp http;
    private final ObjectMapper json;
    private final OutboundBudget budget;

    ConnectedRunner(IntegrationRepository configs, IntegrationService integrations, ConnectedRunRepository runs,
                    TraceRepository traces, TargetHttp http, ObjectMapper json, OutboundBudget budget) {
        this.configs = configs;
        this.integrations = integrations;
        this.runs = runs;
        this.traces = traces;
        this.http = http;
        this.json = json;
        this.budget = budget;
    }

    RunResult run(String workspace, String integrationId, String profileId, Scenario scenario) {
        var app = configs.get(workspace, integrationId);
        var target = integrations.requireCurrentTarget(app);
        var profile = configs.profile(workspace, integrationId, profileId);
        boolean sample = target.id() == Target.SAMPLE;
        boolean validPath = profile.path().equals(target.requestPath()) ||
                sample && profile.path().equals("/demo/orders/unsafe");
        if (!validPath || !profile.method().equals(target.method())) {
            throw new ResponseStatusException(BAD_REQUEST, "Saved profile no longer matches the approved endpoint");
        }
        if (!sample && scenario == Scenario.SLOW) {
            throw new ResponseStatusException(BAD_REQUEST, "Controlled delay requires the reference delay contract");
        }
        return budget.execute(() -> execute(workspace, app, target, profile, scenario));
    }

    private RunResult execute(String workspace, IntegrationRepository.Entry app, ApprovedTarget target,
                              Profile profile, Scenario scenario) {
        var id = UUID.randomUUID().toString();
        var created = Instant.now();
        var trace = new SimulationEngine.Trace();
        var key = profile.keyHeader().isBlank() ? null : UUID.randomUUID().toString();
        boolean sample = target.id() == Target.SAMPLE;
        var mode = sample ? (profile.path().endsWith("/unsafe") ? "unsafe" : "protected") : "configured";
        boolean repeated = scenario == Scenario.DUPLICATE || scenario == Scenario.RETRY;
        var attempts = new ArrayList<Attempt>();
        if (scenario == Scenario.DUPLICATE) {
            var barrier = new CyclicBarrier(2);
            try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
                var first = pool.submit(() -> {
                    barrier.await(2, TimeUnit.SECONDS);
                    return attempt(target, profile, workspace, id, key, scenario, 1, trace);
                });
                var second = pool.submit(() -> {
                    barrier.await(2, TimeUnit.SECONDS);
                    return attempt(target, profile, workspace, id, key, scenario, 2, trace);
                });
                attempts.add(first.get());
                attempts.add(second.get());
            } catch (InterruptedException failure) {
                Thread.currentThread().interrupt();
                trace.add(0, "ERROR", "Concurrent execution interrupted", null, null);
            } catch (ExecutionException failure) {
                trace.add(0, "ERROR", "Concurrent attempt could not start or complete", null, null);
            }
        } else {
            attempts.add(attempt(target, profile, workspace, id, key, scenario, 1, trace));
            if (scenario == Scenario.RETRY) {
                trace.add(2, "RETRY", "Retrying the same saved profile and logical request", null, null);
                attempts.add(attempt(target, profile, workspace, id, key, scenario, 2, trace));
            }
        }

        boolean responsesPassed = attempts.size() == (repeated ? 2 : 1)
                && attempts.stream().allMatch(item -> item.error() == null && item.status() != null
                    && item.status() >= 200 && item.status() < 300)
                && (scenario != Scenario.SLOW || attempts.getFirst().durationMs() >= 1200);
        Integer expected = sample ? (mode.equals("unsafe") && repeated ? 2 : 1) : null;
        List<Long> ids = sample ? verify(target, workspace, id, mode, trace) : null;
        boolean contractMatches = ids != null && ids.size() == expected && ids.stream().distinct().count() == ids.size()
                && attempts.stream().allMatch(attempt -> attempt.orderId() != null && ids.contains(attempt.orderId()))
                && attempts.stream().map(Attempt::orderId).distinct().count() == ids.size();
        var conclusion = sample ? (contractMatches && responsesPassed ? Conclusion.VERIFIED : Conclusion.INCONCLUSIVE)
                : (responsesPassed ? Conclusion.UNVERIFIED : Conclusion.INCONCLUSIVE);
        var state = responsesPassed && (!sample || contractMatches) ? State.PASSED : State.FAILED;
        int duplicates = ids == null ? 0 : Math.max(0, ids.size() - 1);
        int prevented = conclusion == Conclusion.VERIFIED && repeated && mode.equals("protected") ? 1 : 0;

        String explanation = switch (conclusion) {
            case VERIFIED -> "The target verification endpoint returned the expected records and matching receipt IDs.";
            case UNVERIFIED -> "HTTP observations are available. This target has no approved record verification contract.";
            case INCONCLUSIVE -> sample ? "The HTTP attempts or verification evidence did not satisfy this scenario."
                    : "The HTTP attempts did not complete as expected. Target records are unknown.";
        };
        trace.add(0, "OUTCOME", conclusion + " · " + explanation, null, null);
        boolean timeline = true;
        try {
            traces.save(new RequestTrace(id, workspace, created, trace.events(), "connected"));
        } catch (RuntimeException failure) {
            timeline = false;
            LoggerFactory.getLogger(getClass()).error("Mongo trace write failed for connected run {}", id, failure);
        }
        Boolean same = attempts.size() == 2 && attempts.stream().allMatch(attempt -> attempt.digest() != null)
                ? attempts.getFirst().digest().equals(attempts.getLast().digest()) : null;
        var evidence = new Evidence(List.copyOf(attempts), ids == null ? List.of() : ids, key, same, explanation, timeline);
        var result = new RunResult(id, app.id(), profile.id(), app.name(), profile.name(), scenario, mode.toUpperCase(Locale.ROOT),
                state, conclusion, attempts.size(), expected, ids == null ? null : ids.size(), duplicates, prevented,
                trace.elapsedMs(), created, evidence);
        try {
            runs.save(workspace, result);
        } catch (org.springframework.dao.DataAccessException failure) {
            LoggerFactory.getLogger(getClass()).error("MySQL result write failed for connected run {}", id, failure);
            throw new ResponseStatusException(SERVICE_UNAVAILABLE,
                    "Target may have processed requests. The result could not be saved for run " + id);
        }
        return result;
    }

    private Attempt attempt(ApprovedTarget target, Profile profile, String workspace, String run, String key,
                            Scenario scenario, int index, SimulationEngine.Trace trace) {
        trace.add(index, "STARTED", profile.method() + " " + profile.path(), null, null);
        var response = http.attempt(target, profile, workspace, run, key, scenario == Scenario.SLOW);
        Long order = target.id() == Target.SAMPLE && response.success() ? receiptId(response.body()) : null;
        var outcome = response.success() ? "RESPONSE" : "ERROR";
        trace.add(index, outcome, response.error() == null ? "Target returned " + response.body().length + " bytes"
                : response.error(), response.status(), order);
        if (index == 1 && response.success() && (scenario == Scenario.RETRY || scenario == Scenario.RESPONSE_LOST)) {
            outcome = "RESPONSE_LOST";
            trace.add(index, outcome, "Simulated client response loss after observing the target response", 504, order);
        }
        return new Attempt(index, response.status(), response.durationMs(), response.body().length,
                response.error() == null ? digest(response.body()) : null, order, outcome,
                response.error() != null ? response.error() : response.success() ? null : "Target returned a non-success status");
    }

    private List<Long> verify(ApprovedTarget target, String workspace, String id, String mode, SimulationEngine.Trace trace) {
        var response = http.verify(target, workspace, id, mode);
        if (response.success()) {
            try {
                var node = json.readTree(response.body()).path("orderIds");
                if (node.isArray() && node.size() <= 32) {
                    var ids = new ArrayList<Long>();
                    for (var item : node) {
                        if (!item.isIntegralNumber() || !item.canConvertToLong() || item.asLong() < 1) return null;
                        ids.add(item.asLong());
                    }
                    trace.add(0, "VERIFICATION", "Target returned record IDs " + ids, response.status(), null);
                    return List.copyOf(ids);
                }
            } catch (IOException | NullPointerException failure) {
                // Invalid responses do not provide verification evidence.
            }
        }
        trace.add(0, "ERROR", "Target verification unavailable or invalid", response.status(), null);
        return null;
    }

    private Long receiptId(byte[] body) {
        try {
            var id = json.readTree(body).path("id");
            return id.isIntegralNumber() && id.canConvertToLong() && id.asLong() > 0 ? id.asLong() : null;
        } catch (IOException | NullPointerException failure) {
            return null;
        }
    }

    private String digest(byte[] body) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body));
        } catch (java.security.NoSuchAlgorithmException failure) {
            throw new IllegalStateException(failure);
        }
    }
}

package com.retriova.lab;

import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;
import static com.retriova.lab.ApiModels.*;

final class ConnectedModels {
    private ConnectedModels() {}

    enum Connection { UNCHECKED, CONNECTED, UNREACHABLE, MISCONFIGURED }
    enum Conclusion { VERIFIED, UNVERIFIED, INCONCLUSIVE }
    enum Target { SAMPLE, LOCAL }
    record Registration(@NotBlank @Size(max = 80) String name, @NotNull @Size(max = 240) String description,
                        @NotNull Target target, @NotBlank @Size(max = 200) String baseUrl) {}
    record ProfileInput(@NotBlank @Size(max = 80) String name, @Pattern(regexp = "GET|POST") @NotNull String method,
                        @NotBlank @Size(max = 160) String path, @NotNull @Size(max = 4096) String requestJson,
                        @NotNull @Pattern(regexp = "[A-Za-z0-9 ._-]{0,80}") String testLabel,
                        @NotNull @Pattern(regexp = "Idempotency-Key|X-Idempotency-Key|") String keyHeader) {}
    record Application(String id, String name, String description, Target target, String baseUrl, Connection connection) {}
    record Profile(String id, String name, String method, String path, String requestJson, String testLabel, String keyHeader) {}
    record ApprovedTarget(Target id, String baseUrl, String probePath, String requestPath, String method) {}
    record Request(@NotNull Scenario scenario) {}
    record Attempt(int number, Integer status, long durationMs, int responseBytes, String digest,
                   Long orderId, String outcome, String error) {}
    record Evidence(List<Attempt> requests, List<Long> verifiedOrderIds, String retryKey,
                    Boolean sameResponse, String explanation, boolean timelineAvailable) {}
    record RunResult(String id, String integrationId, String profileId, String integrationName, String profileName,
                     Scenario scenario, String mode, State execution, Conclusion verification, int attempts,
                     Integer expectedRecords, Integer verifiedRecords, int duplicates, int prevented,
                     long durationMs, Instant createdAt, Evidence evidence) {}
    record Totals(long total, long passed, long failed, long verified, long unverified, long inconclusive,
                  long duplicates, long prevented) {}
    record Breakdown(Scenario scenario, long demo, long connected) {}
    record Overview(Totals connected, List<Breakdown> scenarios) {}
}

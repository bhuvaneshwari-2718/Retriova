package com.retriova.lab;

import java.net.URI;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import static com.retriova.lab.ConnectedModels.*;
import static org.springframework.http.HttpStatus.BAD_REQUEST;

@Component
class ApprovedTargets {
    private final ApprovedTarget sample;
    private final ApprovedTarget local;

    ApprovedTargets(String sampleOrigin, String localOrigin, String localProbe, String localPath, String localMethod) {
        this(sampleOrigin, localOrigin, localProbe, localPath, localMethod, false, "");
    }

    @org.springframework.beans.factory.annotation.Autowired
    ApprovedTargets(
            @Value("${RETRIOVA_SAMPLE_ORIGIN:http://localhost:8081}") String sampleOrigin,
            @Value("${RETRIOVA_LOCAL_ORIGIN:}") String localOrigin,
            @Value("${RETRIOVA_LOCAL_PROBE:/health}") String localProbe,
            @Value("${RETRIOVA_LOCAL_ENDPOINT:/orders}") String localPath,
            @Value("${RETRIOVA_LOCAL_METHOD:POST}") String localMethod,
            @Value("${retriova.public-demo:false}") boolean publicDemo,
            @Value("${RAILWAY_ENVIRONMENT_ID:}") String railwayEnvironment) {
        if (!railwayEnvironment.isBlank() && !publicDemo) {
            throw new IllegalArgumentException("Railway requires Retriova public demo mode");
        }
        if (publicDemo && !List.of("http://sample-target:8081", "http://sample-target.railway.internal:8081")
                .contains(sampleOrigin)) {
            throw new IllegalArgumentException("Public demo requires the fixed private sample target origin");
        }
        validateOrigin(sampleOrigin, "sample-target", "localhost", "sample-target.railway.internal");
        sample = new ApprovedTarget(Target.SAMPLE, sampleOrigin, "/demo/products", "/demo/orders/protected", "POST");
        if (!publicDemo && !localOrigin.isBlank()) {
            validateOrigin(localOrigin, "host.docker.internal", "localhost");
            if (!safePath(localProbe) || !safePath(localPath) || !List.of("GET", "POST").contains(localMethod)) {
                throw new IllegalArgumentException("Invalid approved local paths or method");
            }
            local = new ApprovedTarget(Target.LOCAL, localOrigin, localProbe, localPath, localMethod);
        } else {
            local = null;
        }
    }

    List<ApprovedTarget> list() { return local == null ? List.of(sample) : List.of(sample, local); }

    ApprovedTarget require(Target target) {
        return list().stream().filter(candidate -> candidate.id() == target).findFirst().orElseThrow(
                () -> new ResponseStatusException(BAD_REQUEST, "This target has not been enabled by the operator"));
    }

    ApprovedTarget find(Target target) {
        return list().stream().filter(candidate -> candidate.id() == target).findFirst().orElse(null);
    }

    private static void validateOrigin(String value, String... allowedHosts) {
        URI uri = URI.create(value);
        if (!List.of("http", "https").contains(uri.getScheme()) || uri.getHost() == null
                || !List.of(allowedHosts).contains(uri.getHost()) || uri.getUserInfo() != null
                || uri.getPort() < 1024 || uri.getPort() > 65535 || !uri.getRawPath().isEmpty()
                || uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw new IllegalArgumentException("Approved targets must use an exact local development origin with an explicit port");
        }
    }

    private static boolean safePath(String path) {
        return path.length() <= 160 && path.matches("/[A-Za-z0-9_-]+(/[A-Za-z0-9_-]+)*");
    }
}

package com.retriova.lab;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static com.retriova.lab.ConnectedModels.*;
import static org.springframework.http.HttpStatus.*;

@Service
class IntegrationService {
    private final IntegrationRepository configs;
    private final ApprovedTargets approved;
    private final TargetHttp http;
    private final ObjectMapper json;

    IntegrationService(IntegrationRepository configs, ApprovedTargets approved, TargetHttp http, ObjectMapper json) {
        this.configs = configs;
        this.approved = approved;
        this.http = http;
        this.json = json;
    }

    List<ApprovedTarget> targets() { return approved.list(); }

    List<Application> list(String workspace) { return configs.list(workspace).stream().map(this::view).toList(); }

    Application get(String workspace, String id) { return view(configs.get(workspace, id)); }

    Application create(String workspace, Registration input) {
        validateTarget(input);
        if (configs.list(workspace).size() >= 100) throw new ResponseStatusException(CONFLICT, "Integration limit reached");
        return view(configs.create(workspace, input));
    }

    @Transactional
    Application sample(String workspace) {
        var target = approved.require(Target.SAMPLE);
        var app = configs.list(workspace).stream()
                .filter(entry -> entry.target() == Target.SAMPLE && target.baseUrl().equals(entry.origin()))
                .map(this::view).findFirst().orElseGet(() -> create(workspace, new Registration("Reference Orders",
                        "Independent Spring Boot sample backend", Target.SAMPLE, target.baseUrl())));
        var profiles = configs.profiles(workspace, app.id());
        for (var mode : List.of("unsafe", "protected")) {
            if (profiles.stream().anyMatch(profile -> profile.path().equals("/demo/orders/" + mode))) continue;
            saveProfile(workspace, app.id(), null, new ProfileInput(
                    mode.equals("unsafe") ? "Unsafe order demo" : "Protected order", "POST", "/demo/orders/" + mode,
                    "{\"sku\":\"SIGNAL\",\"quantity\":1}", "", "Idempotency-Key"));
        }
        return app;
    }

    Application edit(String workspace, String id, Registration input) {
        validateTarget(input);
        if (configs.get(workspace, id).target() != input.target()) {
            throw new ResponseStatusException(BAD_REQUEST, "Create another integration to change the approved target");
        }
        configs.edit(workspace, id, input);
        return get(workspace, id);
    }

    void remove(String workspace, String id) {
        configs.get(workspace, id);
        configs.archive(workspace, id);
    }

    Application probe(String workspace, String id) {
        var target = currentTarget(configs.get(workspace, id));
        Connection connection = Connection.MISCONFIGURED;
        if (target != null) {
            var response = http.probe(target);
            connection = response.success() ? Connection.CONNECTED :
                    response.status() == null ? Connection.UNREACHABLE : Connection.MISCONFIGURED;
        }
        configs.connection(workspace, id, connection);
        return get(workspace, id);
    }

    List<Profile> profiles(String workspace, String id) {
        configs.get(workspace, id);
        return configs.profiles(workspace, id);
    }

    Profile saveProfile(String workspace, String id, String profile, ProfileInput input) {
        var app = configs.get(workspace, id);
        var target = requireCurrentTarget(app);
        boolean validPath = input.path().equals(target.requestPath()) ||
                app.target() == Target.SAMPLE && input.path().equals("/demo/orders/unsafe");
        if (!validPath || !input.method().equals(target.method())) {
            throw new ResponseStatusException(BAD_REQUEST, "Method and path must match the operator-approved endpoint");
        }
        if (app.target() == Target.SAMPLE && !input.keyHeader().equals("Idempotency-Key")) {
            throw new ResponseStatusException(BAD_REQUEST, "Reference orders require Idempotency-Key");
        }
        if (input.method().equals("GET") && !input.requestJson().isBlank()) {
            throw new ResponseStatusException(BAD_REQUEST, "GET profiles require an empty body");
        }
        if (input.method().equals("POST")) {
            if (input.requestJson().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 4096) {
                throw new ResponseStatusException(BAD_REQUEST, "POST body exceeds 4096 UTF-8 bytes");
            }
            try {
                if (!json.reader().with(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                        .readTree(input.requestJson()).isObject()) throw new IllegalArgumentException();
            } catch (JsonProcessingException | IllegalArgumentException failure) {
                throw new ResponseStatusException(BAD_REQUEST, "POST body must be one valid JSON object");
            }
        }
        if (profile != null) configs.profile(workspace, id, profile);
        else if (configs.profiles(workspace, id).size() >= 100) {
            throw new ResponseStatusException(CONFLICT, "Profile limit reached");
        }
        return configs.saveProfile(workspace, id, profile, input);
    }

    void removeProfile(String workspace, String id, String profile) {
        configs.get(workspace, id);
        configs.profile(workspace, id, profile);
        configs.archiveProfile(workspace, id, profile);
    }

    private Application view(IntegrationRepository.Entry entry) {
        var target = currentTarget(entry);
        return new Application(entry.id(), entry.name(), entry.description(), entry.target(),
                entry.origin(), target == null ? Connection.MISCONFIGURED : entry.connection());
    }

    ApprovedTarget requireCurrentTarget(IntegrationRepository.Entry entry) {
        var target = currentTarget(entry);
        if (target == null) throw new ResponseStatusException(BAD_REQUEST, "Approved origin changed. Register the new origin.");
        return target;
    }

    private ApprovedTarget currentTarget(IntegrationRepository.Entry entry) {
        var target = approved.find(entry.target());
        return target != null && target.baseUrl().equals(entry.origin()) ? target : null;
    }

    private void validateTarget(Registration input) {
        if (!approved.require(input.target()).baseUrl().equals(input.baseUrl())) {
            throw new ResponseStatusException(BAD_REQUEST, "Base URL must match the operator-approved origin");
        }
    }
}

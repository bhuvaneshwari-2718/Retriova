package com.retriova.lab;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static com.retriova.lab.ApiModels.Event;
import static com.retriova.lab.ConnectedModels.*;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api")
class IntegrationController {
    private static final String SPACE = "X-Lab-Workspace";
    private static final String UUID = "[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}";
    private final IntegrationService integrations;
    private final ConnectedRunner runner;
    private final ConnectedRunRepository runs;
    private final TraceRepository traces;
    private final WorkspaceGate gate;
    private final OutboundBudget budget;

    IntegrationController(IntegrationService integrations, ConnectedRunner runner, ConnectedRunRepository runs,
                          TraceRepository traces, WorkspaceGate gate, OutboundBudget budget) {
        this.integrations = integrations;
        this.runner = runner;
        this.runs = runs;
        this.traces = traces;
        this.gate = gate;
        this.budget = budget;
    }

    @GetMapping("/integration-targets")
    List<ApprovedTarget> targets() { return integrations.targets(); }

    @GetMapping("/integrations")
    List<Application> list(@RequestHeader(SPACE) @Pattern(regexp = UUID) String workspace) {
        return gate.access(workspace, false, () -> integrations.list(workspace));
    }

    @PostMapping("/integrations")
    ResponseEntity<Application> create(@RequestHeader(SPACE) @Pattern(regexp = UUID) String workspace,
                                       @Valid @RequestBody Registration input) {
        var app = gate.access(workspace, true, () -> integrations.create(workspace, input));
        return ResponseEntity.created(URI.create("/api/integrations/" + app.id())).body(app);
    }

    @PutMapping("/integrations/sample")
    Application sample(@RequestHeader(SPACE) @Pattern(regexp = UUID) String workspace) {
        return gate.access(workspace, true, () -> integrations.sample(workspace));
    }

    @GetMapping("/integrations/{id}")
    Application get(@RequestHeader(SPACE) @Pattern(regexp = UUID) String workspace,
                    @PathVariable @Pattern(regexp = UUID) String id) {
        return gate.access(workspace, false, () -> integrations.get(workspace, id));
    }

    @PutMapping("/integrations/{id}")
    Application edit(@RequestHeader(SPACE) @Pattern(regexp = UUID) String workspace,
                     @PathVariable @Pattern(regexp = UUID) String id, @Valid @RequestBody Registration input) {
        return gate.access(workspace, true, () -> integrations.edit(workspace, id, input));
    }

    @DeleteMapping("/integrations/{id}")
    @ResponseStatus(NO_CONTENT)
    void remove(@RequestHeader(SPACE) @Pattern(regexp = UUID) String workspace,
                @PathVariable @Pattern(regexp = UUID) String id) {
        gate.access(workspace, true, () -> { integrations.remove(workspace, id); return null; });
    }

    @PostMapping("/integrations/{id}/connection")
    Application probe(@RequestHeader(SPACE) @Pattern(regexp = UUID) String workspace,
                      @PathVariable @Pattern(regexp = UUID) String id) {
        return gate.access(workspace, true, () -> budget.execute(() -> integrations.probe(workspace, id)));
    }

    @GetMapping("/integrations/{id}/profiles")
    List<Profile> profiles(@RequestHeader(SPACE) @Pattern(regexp = UUID) String workspace,
                           @PathVariable @Pattern(regexp = UUID) String id) {
        return gate.access(workspace, false, () -> integrations.profiles(workspace, id));
    }

    @PostMapping("/integrations/{id}/profiles")
    @ResponseStatus(CREATED)
    Profile addProfile(@RequestHeader(SPACE) @Pattern(regexp = UUID) String workspace,
                       @PathVariable @Pattern(regexp = UUID) String id, @Valid @RequestBody ProfileInput input) {
        return gate.access(workspace, true, () -> integrations.saveProfile(workspace, id, null, input));
    }

    @PutMapping("/integrations/{id}/profiles/{profile}")
    Profile editProfile(@RequestHeader(SPACE) @Pattern(regexp = UUID) String workspace,
                        @PathVariable @Pattern(regexp = UUID) String id,
                        @PathVariable @Pattern(regexp = UUID) String profile, @Valid @RequestBody ProfileInput input) {
        return gate.access(workspace, true, () -> integrations.saveProfile(workspace, id, profile, input));
    }

    @DeleteMapping("/integrations/{id}/profiles/{profile}")
    @ResponseStatus(NO_CONTENT)
    void removeProfile(@RequestHeader(SPACE) @Pattern(regexp = UUID) String workspace,
                       @PathVariable @Pattern(regexp = UUID) String id,
                       @PathVariable @Pattern(regexp = UUID) String profile) {
        gate.access(workspace, true, () -> { integrations.removeProfile(workspace, id, profile); return null; });
    }

    @PostMapping("/integrations/{id}/profiles/{profile}/runs")
    ResponseEntity<RunResult> run(@RequestHeader(SPACE) @Pattern(regexp = UUID) String workspace,
                       @PathVariable @Pattern(regexp = UUID) String id,
                       @PathVariable @Pattern(regexp = UUID) String profile, @Valid @RequestBody Request input) {
        var result = gate.access(workspace, false, () -> runner.run(workspace, id, profile, input.scenario()));
        return ResponseEntity.created(URI.create("/api/connected-runs/" + result.id())).body(result);
    }

    @GetMapping("/connected-runs")
    List<RunResult> history(@RequestHeader(SPACE) @Pattern(regexp = UUID) String workspace,
                            @RequestParam(required = false) @Pattern(regexp = UUID) String integration,
                            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int limit,
                            @RequestParam(defaultValue = "0") @Min(0) @Max(100000) int offset) {
        return gate.access(workspace, false, () -> runs.list(workspace, integration, limit, offset));
    }

    @GetMapping("/connected-runs/{id}")
    RunResult detail(@RequestHeader(SPACE) @Pattern(regexp = UUID) String workspace,
                     @PathVariable @Pattern(regexp = UUID) String id) {
        return gate.access(workspace, false, () -> runs.get(workspace, id));
    }

    @GetMapping("/connected-runs/{id}/timeline")
    List<Event> timeline(@RequestHeader(SPACE) @Pattern(regexp = UUID) String workspace,
                         @PathVariable @Pattern(regexp = UUID) String id) {
        return gate.access(workspace, false, () -> {
            runs.get(workspace, id);
            return traces.findByWorkspaceAndId(workspace, id).orElseThrow(
                    () -> new ResponseStatusException(NOT_FOUND, "Connected timeline is unavailable")).events();
        });
    }

    @GetMapping("/connected-overview")
    Overview overview(@RequestHeader(SPACE) @Pattern(regexp = UUID) String workspace) {
        return gate.access(workspace, false, () -> runs.overview(workspace));
    }
}

package com.retriova.lab;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static com.retriova.lab.ApiModels.*;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api")
class LabController {
    private static final String WORKSPACE = "X-Lab-Workspace";
    private static final String UUID_PATTERN = "[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}";
    private final LabService lab;
    private final OrderService orders;
    private final Catalog catalog;
    private final WorkspaceGate gate;

    LabController(LabService lab, OrderService orders, Catalog catalog, WorkspaceGate gate) {
        this.lab = lab;
        this.orders = orders;
        this.catalog = catalog;
        this.gate = gate;
    }

    @GetMapping("/products")
    List<Product> products() { return catalog.products(); }

    @PostMapping("/orders")
    ResponseEntity<Order> place(@RequestHeader(WORKSPACE) @Pattern(regexp = UUID_PATTERN) String workspace,
                                @RequestHeader("Idempotency-Key") @Pattern(regexp = "[A-Za-z0-9._-]{1,80}") String key,
                                @RequestParam(defaultValue = "false") boolean simulateTimeout,
                                @Valid @RequestBody Cart cart) {
        return gate.access(workspace, false, () -> {
            var receipt = orders.place(workspace, null, key, cart);
            if (simulateTimeout && !receipt.replayed()) {
                throw new ResponseStatusException(GATEWAY_TIMEOUT, "Simulated timeout after commit. Retry the same cart.");
            }
            return ResponseEntity.status(receipt.replayed() ? OK : CREATED).body(receipt);
        });
    }

    @PostMapping("/experiments")
    ResponseEntity<Result> run(@RequestHeader(WORKSPACE) @Pattern(regexp = UUID_PATTERN) String workspace,
                               @Valid @RequestBody Run request) {
        var result = gate.access(workspace, false, () -> lab.run(workspace, request));
        return ResponseEntity.created(URI.create("/api/experiments/" + result.id())).body(result);
    }

    @GetMapping("/experiments")
    List<Result> history(@RequestHeader(WORKSPACE) @Pattern(regexp = UUID_PATTERN) String workspace) {
        return gate.access(workspace, false, () -> lab.history(workspace));
    }

    @GetMapping("/experiments/{id}")
    Detail detail(@RequestHeader(WORKSPACE) @Pattern(regexp = UUID_PATTERN) String workspace,
                  @PathVariable @Pattern(regexp = UUID_PATTERN) String id) {
        return gate.access(workspace, false, () -> lab.detail(workspace, id));
    }

    @GetMapping("/experiments/{id}/timeline")
    List<Event> timeline(@RequestHeader(WORKSPACE) @Pattern(regexp = UUID_PATTERN) String workspace,
                         @PathVariable @Pattern(regexp = UUID_PATTERN) String id) {
        return gate.access(workspace, false, () -> lab.timeline(workspace, id));
    }

    @GetMapping("/requests")
    List<RequestHistory> requests(@RequestHeader(WORKSPACE) @Pattern(regexp = UUID_PATTERN) String workspace) {
        return gate.access(workspace, false, () -> lab.requests(workspace));
    }

    @GetMapping("/dashboard")
    Stats stats(@RequestHeader(WORKSPACE) @Pattern(regexp = UUID_PATTERN) String workspace) {
        return gate.access(workspace, false, () -> lab.stats(workspace));
    }

    @DeleteMapping("/demo")
    @ResponseStatus(NO_CONTENT)
    void reset(@RequestHeader(WORKSPACE) @Pattern(regexp = UUID_PATTERN) String workspace) {
        gate.access(workspace, true, () -> {
            lab.reset(workspace);
            return null;
        });
    }
}

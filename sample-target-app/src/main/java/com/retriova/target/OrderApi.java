package com.retriova.target;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/demo")
class OrderApi {
    static final List<String> PRODUCTS = List.of("SIGNAL", "ORBIT", "RELAY");
    private static final String UUID = "[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}";
    private static final String WORKSPACE = "X-Retriova-Workspace";
    private static final String RUN = "X-Retriova-Run";
    private final TargetOrderService service;

    OrderApi(TargetOrderService service) { this.service = service; }

    record Cart(@NotBlank @Size(max = 32) String sku, @Min(1) @Max(20) int quantity) {}
    record Receipt(long id, String sku, int quantity, boolean replayed) {}

    @GetMapping("/products")
    List<String> products() { return PRODUCTS; }

    @PostMapping("/orders/{mode}")
    ResponseEntity<Receipt> order(@PathVariable @Pattern(regexp = "unsafe|protected") String mode,
            @RequestHeader(WORKSPACE) @Pattern(regexp = UUID) String workspace,
            @RequestHeader(RUN) @Pattern(regexp = UUID) String run,
            @RequestHeader("Idempotency-Key") @Pattern(regexp = "[A-Za-z0-9._-]{1,80}") String key,
            @RequestHeader(value = "X-Retriova-Delay-Ms", defaultValue = "0") @Min(0) @Max(1200) int delay,
            @Valid @RequestBody Cart cart) throws InterruptedException {
        var receipt = service.create(workspace, run, mode, key, cart);
        Thread.sleep(delay);
        return ResponseEntity.status(receipt.replayed() ? OK : CREATED).body(receipt);
    }

    @GetMapping("/orders/id/{id}")
    Receipt get(@RequestHeader(WORKSPACE) @Pattern(regexp = UUID) String workspace,
                @RequestHeader(RUN) @Pattern(regexp = UUID) String run, @PathVariable long id) {
        return service.get(workspace, run, id);
    }

    @GetMapping("/verification/{mode}")
    Map<String, List<Long>> verify(@PathVariable @Pattern(regexp = "unsafe|protected") String mode,
            @RequestHeader(WORKSPACE) @Pattern(regexp = UUID) String workspace,
            @RequestHeader(RUN) @Pattern(regexp = UUID) String run) {
        return Map.of("orderIds", service.ids(workspace, run, mode));
    }

    @DeleteMapping("/workspace")
    @ResponseStatus(NO_CONTENT)
    void reset(@RequestHeader(WORKSPACE) @Pattern(regexp = UUID) String workspace) {
        service.reset(workspace);
    }
}

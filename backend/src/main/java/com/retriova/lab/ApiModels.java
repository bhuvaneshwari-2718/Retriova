package com.retriova.lab;

import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;

public final class ApiModels {
    private ApiModels() {}

    public enum Mode { UNSAFE, PROTECTED }
    public enum Scenario { NORMAL, SLOW, RESPONSE_LOST, DUPLICATE, RETRY }
    public enum State { RUNNING, PASSED, FAILED }
    public record Product(String sku, String name, String description, int priceCents) {}
    public record Cart(@NotBlank @Size(max = 32) String sku, @Min(1) @Max(20) int quantity) {}
    public record Run(@NotNull Scenario scenario, @NotNull Mode mode,
                      @NotBlank @Size(max = 32) String sku, @Min(1) @Max(20) int quantity) {
        Cart cart() { return new Cart(sku, quantity); }
    }
    public record Order(long id, String sku, int quantity, int totalCents, boolean replayed) {}
    public record Result(String id, Scenario scenario, Mode mode, State state, String sku,
                         int quantity, int attempts, int recordedOrders, int duplicates,
                         int prevented, long durationMs, Instant createdAt) {}
    public record Detail(Result result, List<Order> orders) {}
    public record Stats(long total, long successful, long failed, long duplicates, long prevented) {}
    public record Event(int sequence, int attempt, String type, String message, Integer status,
                        Long orderId, Instant at, long elapsedMs) {}
    public record RequestHistory(String experimentId, Instant createdAt, int eventCount) {}
}

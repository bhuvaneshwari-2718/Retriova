package com.retriova.lab;

import jakarta.persistence.*;
import java.time.Instant;
import static com.retriova.lab.ApiModels.*;

@Entity
@Table(name = "experiments")
class Experiment {
    @Id
    @Column(columnDefinition = "CHAR(36)")
    String id;
    @Column(nullable = false, columnDefinition = "CHAR(36)")
    String workspace;
    @Enumerated(EnumType.STRING)
    Scenario scenario;
    @Enumerated(EnumType.STRING)
    Mode mode;
    String sku;
    int quantity;
    @Enumerated(EnumType.STRING)
    State state;
    int attempts;
    int recordedOrders;
    int prevented;
    long durationMs;
    Instant createdAt;

    protected Experiment() {}

    Experiment(String id, String workspace, Run run) {
        this.id = id;
        this.workspace = workspace;
        scenario = run.scenario();
        mode = run.mode();
        sku = run.sku();
        quantity = run.quantity();
        state = State.RUNNING;
        createdAt = Instant.now();
    }

    Result result() {
        return new Result(id, scenario, mode, state, sku, quantity, attempts, recordedOrders,
                Math.max(0, recordedOrders - 1), prevented, durationMs, createdAt);
    }
}

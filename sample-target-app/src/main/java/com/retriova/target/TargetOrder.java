package com.retriova.target;

import jakarta.persistence.*;

@Entity
@Table(name = "target_orders")
class TargetOrder {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;
    @Column(columnDefinition = "CHAR(36)")
    String workspace;
    @Column(columnDefinition = "CHAR(36)")
    String runId;
    String mode;
    String idemKey;
    String sku;
    int quantity;

    protected TargetOrder() {}

    TargetOrder(String workspace, String runId, String mode, String idemKey, OrderApi.Cart cart) {
        this.workspace = workspace;
        this.runId = runId;
        this.mode = mode;
        this.idemKey = idemKey;
        sku = cart.sku();
        quantity = cart.quantity();
    }
}

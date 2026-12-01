package com.retriova.lab;

import jakarta.persistence.*;
import java.time.Instant;
import static com.retriova.lab.ApiModels.*;

@Entity
@Table(name = "demo_orders")
class DemoOrder {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;
    @Column(columnDefinition = "CHAR(36)")
    String workspace;
    @Column(columnDefinition = "CHAR(36)")
    String experimentId;
    String requestScope;
    String requestKey;
    String sku;
    int quantity;
    int totalCents;
    Instant createdAt;

    protected DemoOrder() {}

    DemoOrder(String workspace, String experimentId, String scope, String key, Cart cart, Product product) {
        this.workspace = workspace;
        this.experimentId = experimentId;
        requestScope = scope;
        requestKey = key;
        sku = cart.sku();
        quantity = cart.quantity();
        totalCents = quantity * product.priceCents();
        createdAt = Instant.now();
    }

    Order receipt(boolean replayed) {
        return new Order(id, sku, quantity, totalCents, replayed);
    }
}

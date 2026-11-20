package com.retriova.lab;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.CONFLICT;
import static com.retriova.lab.ApiModels.*;

@Service
class OrderService {
    private final OrderRepository orders;
    private final Catalog catalog;
    private final TransactionTemplate transaction;

    OrderService(OrderRepository orders, Catalog catalog, PlatformTransactionManager manager) {
        this.orders = orders;
        this.catalog = catalog;
        transaction = new TransactionTemplate(manager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    Order place(String workspace, String experimentId, String key, Cart cart) {
        var product = catalog.require(cart.sku());
        var scope = experimentId == null ? "checkout" : experimentId;
        try {
            return transaction.execute(status -> orders.saveAndFlush(
                    new DemoOrder(workspace, experimentId, scope, key, cart, product)).receipt(false));
        } catch (DataIntegrityViolationException collision) {
            if (key == null) {
                throw collision;
            }
            // Resolve the winning row outside the rolled-back insert transaction.
            return transaction.execute(status -> {
                var winner = orders.findByWorkspaceAndRequestScopeAndRequestKey(workspace, scope, key)
                        .orElseThrow(() -> collision);
                if (!winner.sku.equals(cart.sku()) || winner.quantity != cart.quantity()) {
                    throw new ResponseStatusException(CONFLICT, "This key already belongs to a different cart");
                }
                return winner.receipt(true);
            });
        }
    }
}

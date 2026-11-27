package com.retriova.target;

import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
class TargetOrderService {
    private final TargetOrderRepository orders;

    TargetOrderService(TargetOrderRepository orders) { this.orders = orders; }

    OrderApi.Receipt create(String workspace, String run, String mode, String key, OrderApi.Cart cart) {
        if (!OrderApi.PRODUCTS.contains(cart.sku())) throw new ResponseStatusException(BAD_REQUEST, "Unknown product");
        if (mode.equals("unsafe")) key = null;
        try {
            return receipt(orders.saveAndFlush(new TargetOrder(workspace, run, mode, key, cart)), false);
        } catch (DataIntegrityViolationException collision) {
            if (key == null) throw collision;
            var winner = orders.findByWorkspaceAndRunIdAndModeAndIdemKey(workspace, run, mode, key)
                    .orElseThrow(() -> collision);
            if (!winner.sku.equals(cart.sku()) || winner.quantity != cart.quantity()) {
                throw new ResponseStatusException(CONFLICT, "Key is already bound to another cart");
            }
            return receipt(winner, true);
        }
    }

    OrderApi.Receipt get(String workspace, String run, long id) {
        return receipt(orders.findByWorkspaceAndRunIdAndId(workspace, run, id)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Order not found")), false);
    }

    List<Long> ids(String workspace, String run, String mode) {
        return orders.findByWorkspaceAndRunIdAndModeOrderById(workspace, run, mode).stream().map(order -> order.id).toList();
    }

    @Transactional
    void reset(String workspace) { orders.deleteByWorkspace(workspace); }

    private OrderApi.Receipt receipt(TargetOrder order, boolean replayed) {
        return new OrderApi.Receipt(order.id, order.sku, order.quantity, replayed);
    }
}

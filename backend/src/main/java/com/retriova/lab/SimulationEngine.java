package com.retriova.lab;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import org.springframework.stereotype.Service;
import static com.retriova.lab.ApiModels.*;

@Service
class SimulationEngine {
    private final OrderService orders;

    SimulationEngine(OrderService orders) { this.orders = orders; }

    void execute(Experiment experiment, Trace trace) {
        switch (experiment.scenario) {
            case NORMAL, SLOW, RESPONSE_LOST -> attempt(experiment, trace, 1, null);
            case RETRY -> {
                attempt(experiment, trace, 1, null);
                trace.add(2, "RETRY", "Client retries after the simulated timeout", null, null);
                attempt(experiment, trace, 2, null);
            }
            case DUPLICATE -> {
                var barrier = new CyclicBarrier(2);
                try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
                    var first = executor.submit(() -> attempt(experiment, trace, 1, barrier));
                    var second = executor.submit(() -> attempt(experiment, trace, 2, barrier));
                    first.get();
                    second.get();
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Simulation interrupted", error);
                } catch (ExecutionException error) {
                    throw new IllegalStateException("Concurrent submission failed", error.getCause());
                }
            }
        }
    }

    private void attempt(Experiment experiment, Trace trace, int number, CyclicBarrier barrier) {
        trace.add(number, "STARTED", "Order request started", null, null);
        trace.add(number, "PROCESSING", "Backend validated the sample cart", null, null);
        if (barrier != null) {
            awaitConcurrentRequest(barrier);
        }
        var key = experiment.mode == Mode.PROTECTED ? experiment.id : null;
        var receipt = orders.place(experiment.workspace, experiment.id, key,
                new Cart(experiment.sku, experiment.quantity));
        trace.add(number, receipt.replayed() ? "REPLAYED" : "COMMITTED",
                receipt.replayed() ? "Reused the previously committed order" : "Order committed in MySQL",
                null, receipt.id());

        if (experiment.scenario == Scenario.SLOW) {
            trace.add(number, "DELAY", "Holding the response for 1.2 seconds", null, receipt.id());
            try {
                Thread.sleep(1200);
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Delay interrupted", error);
            }
        }
        boolean lost = number == 1 && (experiment.scenario == Scenario.RESPONSE_LOST
                || experiment.scenario == Scenario.RETRY);
        if (lost) {
            trace.add(number, "RESPONSE_LOST", "Client timed out after the database commit", 504, receipt.id());
        } else {
            trace.add(number, "RESPONSE", "Client received an order receipt", receipt.replayed() ? 200 : 201,
                    receipt.id());
        }
    }

    private void awaitConcurrentRequest(CyclicBarrier barrier) {
        try {
            barrier.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Concurrent submission interrupted", error);
        } catch (BrokenBarrierException | TimeoutException error) {
            throw new IllegalStateException("Concurrent requests did not meet at the barrier", error);
        }
    }

    static class Trace {
        private final long start = System.nanoTime();
        private final List<Event> events = new ArrayList<>();

        synchronized void add(int attempt, String type, String message, Integer status, Long orderId) {
            events.add(new Event(events.size() + 1, attempt, type, message, status, orderId,
                    Instant.now(), elapsedMs()));
        }

        long elapsedMs() { return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start); }
        synchronized List<Event> events() { return List.copyOf(events); }
    }
}

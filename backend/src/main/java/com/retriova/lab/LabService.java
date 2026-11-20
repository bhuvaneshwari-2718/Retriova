package com.retriova.lab;

import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.server.ResponseStatusException;
import static com.retriova.lab.ApiModels.*;
import static org.springframework.http.HttpStatus.*;

@Service
class LabService {
    private static final Logger LOG = LoggerFactory.getLogger(LabService.class);

    private final ExperimentRepository experiments;
    private final OrderRepository orders;
    private final TraceRepository traces;
    private final SimulationEngine engine;
    private final Catalog catalog;
    private final TransactionTemplate transaction;

    LabService(ExperimentRepository experiments, OrderRepository orders, TraceRepository traces,
               SimulationEngine engine, Catalog catalog, PlatformTransactionManager manager) {
        this.experiments = experiments;
        this.orders = orders;
        this.traces = traces;
        this.engine = engine;
        this.catalog = catalog;
        transaction = new TransactionTemplate(manager);
    }

    Result run(String workspace, Run run) {
        catalog.require(run.sku());
        var experiment = experiments.save(new Experiment(UUID.randomUUID().toString(), workspace, run));
        var trace = new SimulationEngine.Trace();
        boolean completed = false;
        try {
            engine.execute(experiment, trace);
            completed = true;
        } catch (RuntimeException failure) {
            LOG.error("Simulation {} failed", experiment.id, failure);
            trace.add(0, "ERROR", "The lab could not complete the scenario", null, null);
        }
        var events = trace.events();
        experiment.attempts = (int) events.stream().filter(e -> e.type().equals("STARTED")).count();
        experiment.prevented = (int) events.stream().filter(e -> e.type().equals("REPLAYED")).count();
        experiment.recordedOrders = recordedOrders(experiment).size();
        boolean repeated = run.scenario() == Scenario.DUPLICATE || run.scenario() == Scenario.RETRY;
        int expectedAttempts = repeated ? 2 : 1;
        int expectedOrders = repeated && run.mode() == Mode.UNSAFE ? 2 : 1;
        experiment.state = completed && experiment.attempts == expectedAttempts
                && experiment.recordedOrders == expectedOrders
                && experiment.prevented == expectedAttempts - expectedOrders ? State.PASSED : State.FAILED;
        trace.add(0, "OUTCOME", "%s · %d committed order(s), %d replay(s)"
                .formatted(experiment.state, experiment.recordedOrders, experiment.prevented), null, null);
        experiment.durationMs = trace.elapsedMs();
        try {
            traces.save(new RequestTrace(experiment.id, workspace, experiment.createdAt, trace.events()));
        } catch (RuntimeException failure) {
            LOG.error("Could not persist timeline for {}", experiment.id, failure);
            experiment.state = State.FAILED;
        }
        return experiments.save(experiment).result();
    }

    List<Result> history(String workspace) {
        return experiments.findTop100ByWorkspaceOrderByCreatedAtDescIdDesc(workspace)
                .stream().map(Experiment::result).toList();
    }

    Detail detail(String workspace, String id) {
        var experiment = require(workspace, id);
        return new Detail(experiment.result(), recordedOrders(experiment));
    }

    List<Event> timeline(String workspace, String id) {
        require(workspace, id);
        return traces.findByWorkspaceAndId(workspace, id).orElseThrow(() ->
                new ResponseStatusException(NOT_FOUND, "Timeline is unavailable for this run")).events();
    }

    List<RequestHistory> requests(String workspace) {
        return traces.findTop100ByWorkspaceOrderByCreatedAtDescIdDesc(workspace).stream()
                .map(trace -> new RequestHistory(trace.id(), trace.createdAt(), trace.events().size())).toList();
    }

    Stats stats(String workspace) { return experiments.totals(workspace).stats(); }

    void reset(String workspace) {
        // Delete trace documents first so a failed Mongo operation leaves MySQL untouched.
        traces.deleteByWorkspace(workspace);
        transaction.executeWithoutResult(status -> {
            orders.deleteWorkspace(workspace);
            experiments.deleteWorkspace(workspace);
        });
    }

    private Experiment require(String workspace, String id) {
        return experiments.findByWorkspaceAndId(workspace, id)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Experiment not found"));
    }

    private List<Order> recordedOrders(Experiment experiment) {
        return orders.findByWorkspaceAndExperimentIdOrderById(experiment.workspace, experiment.id)
                .stream().map(order -> order.receipt(false)).toList();
    }
}

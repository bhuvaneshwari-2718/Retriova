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
    private final ConnectedRunRepository connected;
    private final ApprovedTargets targets;
    private final TargetHttp targetHttp;
    private final OutboundBudget budget;
    private final TransactionTemplate transaction;

    LabService(ExperimentRepository experiments, OrderRepository orders, TraceRepository traces,
               SimulationEngine engine, Catalog catalog, PlatformTransactionManager manager,
               ConnectedRunRepository connected, ApprovedTargets targets, TargetHttp targetHttp, OutboundBudget budget) {
        this.experiments = experiments;
        this.orders = orders;
        this.traces = traces;
        this.engine = engine;
        this.catalog = catalog;
        this.connected = connected;
        this.targets = targets;
        this.targetHttp = targetHttp;
        this.budget = budget;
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
        return traces.findDemo(workspace, org.springframework.data.domain.PageRequest.of(0, 100,
                org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC, "createdAt", "id"))).stream()
                .map(trace -> new RequestHistory(trace.id(), trace.createdAt(), trace.events().size())).toList();
    }

    Stats stats(String workspace) { return experiments.totals(workspace).stats(); }

    void reset(String workspace) { deleteWorkspace(workspace, false); }

    void expire(String workspace) { deleteWorkspace(workspace, true); }

    private void deleteWorkspace(String workspace, boolean expired) {
        if (connected.hasSampleIntegration(workspace)) {
            var sample = targets.require(ConnectedModels.Target.SAMPLE);
            var response = expired ? targetHttp.reset(sample, workspace)
                    : budget.execute(() -> targetHttp.reset(sample, workspace));
            if (!response.success()) throw new ResponseStatusException(SERVICE_UNAVAILABLE, "Reference workspace reset failed. Retry when the sample is reachable.");
        }
        // Delete trace documents first so a failed Mongo operation leaves MySQL untouched.
        traces.deleteByWorkspace(workspace);
        transaction.executeWithoutResult(status -> {
            connected.delete(workspace);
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

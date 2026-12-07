package com.retriova.lab;

import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "retriova.public-demo", havingValue = "true")
class PublicDemoMaintenance {
    private final PublicDemoSessions sessions;
    private final WorkspaceGate gate;
    private final LabService lab;

    PublicDemoMaintenance(PublicDemoSessions sessions, WorkspaceGate gate, LabService lab) {
        this.sessions = sessions;
        this.gate = gate;
        this.lab = lab;
    }

    @Scheduled(fixedDelay = 60000, initialDelay = 60000)
    void purgeExpired() {
        for (String workspace : sessions.expired()) {
            if (!sessions.idle(workspace)) continue;
            try {
                gate.access(workspace, true, () -> {
                    lab.expire(workspace);
                    sessions.remove(workspace);
                    return null;
                });
            } catch (RuntimeException failure) {
                LoggerFactory.getLogger(getClass()).warn("Expired demo workspace cleanup will retry ({})",
                        failure.getClass().getSimpleName());
            }
        }
    }
}

package com.retriova.lab;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "retriova.public-demo=true", "retriova.hosted-gateway=true",
    "RETRIOVA_SESSION_SECRET=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
    "RETRIOVA_SAMPLE_ORIGIN=http://sample-target:8081",
    "RETRIOVA_GATEWAY_SECRET=0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
})
@AutoConfigureMockMvc
class HostedGatewayIntegrationTest {
    private static final String KEY = "0123456789abcdef".repeat(4);
    @Autowired MockMvc http;
    @Autowired JdbcTemplate sql;
    @Autowired PublicDemoSessions sessions;

    @Test
    void directRequestsAreDeniedBeforeSessionCreation() throws Exception {
        http.perform(get("/api/session")).andExpect(status().isForbidden())
                .andExpect(header().doesNotExist("Set-Cookie"));
        http.perform(get("/api/session").header("X-Retriova-Gateway", "x".repeat(64)))
                .andExpect(status().isForbidden()).andExpect(header().doesNotExist("Set-Cookie"));
        http.perform(get("/api/dashboard").header("X-Retriova-Gateway", KEY))
                .andExpect(status().isPreconditionRequired());
        http.perform(get("/api/session").header("X-Retriova-Gateway", KEY))
                .andExpect(status().isNoContent()).andExpect(header().exists("Set-Cookie"));
    }

    @Test
    void sharedBudgetRejectsBeyondTheWindowCap() {
        sql.update("INSERT INTO public_demo_budgets VALUES ('gateway_test',0,0)");
        try {
            assertThat(sessions.useGlobalBudget("gateway_test", 1)).isTrue();
            assertThat(sessions.useGlobalBudget("gateway_test", 1)).isFalse();
        } finally {
            sql.update("DELETE FROM public_demo_budgets WHERE action='gateway_test'");
        }
    }
}

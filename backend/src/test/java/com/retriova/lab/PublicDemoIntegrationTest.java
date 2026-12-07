package com.retriova.lab;

import jakarta.servlet.http.Cookie;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "retriova.public-demo=true",
    "RETRIOVA_SESSION_SECRET=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
    "RETRIOVA_SAMPLE_ORIGIN=http://sample-target:8081",
    "RETRIOVA_LOCAL_ORIGIN=http://host.docker.internal:9090"
})
@AutoConfigureMockMvc
class PublicDemoIntegrationTest {
    @Autowired MockMvc http;
    @Autowired JdbcTemplate sql;
    @Autowired PublicDemoMaintenance maintenance;

    @Test
    void isolatesSessionsRejectsForgedCookiesAndDisablesLocalTargets() throws Exception {
        http.perform(get("/api/dashboard")).andExpect(status().isPreconditionRequired());
        var first = enroll();
        var second = enroll();
        try {
            String workspace = workspace(first);
            http.perform(post("/api/experiments").cookie(first).header("X-Lab-Workspace", UUID.randomUUID())
                    .contentType("application/json").content("""
                        {"scenario":"NORMAL","mode":"PROTECTED","sku":"SIGNAL","quantity":1}
                        """)).andExpect(status().isCreated());
            http.perform(get("/api/dashboard").cookie(first)).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1));
            http.perform(get("/api/dashboard").cookie(second).header("X-Lab-Workspace", workspace))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
            http.perform(get("/api/dashboard").cookie(new Cookie(first.getName(), workspace + "." + "x".repeat(43))))
                    .andExpect(status().isPreconditionRequired());
            http.perform(get("/api/integration-targets").cookie(first)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].id").value("SAMPLE"));
            http.perform(post("/api/integrations").cookie(first).header("X-Lab-Workspace", workspace)
                    .contentType("application/json").content("""
                        {"target":"LOCAL","baseUrl":"http://host.docker.internal:9090","name":"Local","description":""}
                        """)).andExpect(status().isBadRequest());
            http.perform(delete("/api/demo").cookie(second).header("X-Lab-Workspace", workspace)
                    .header("Sec-Fetch-Site", "cross-site")).andExpect(status().isForbidden());
        } finally {
            expire(first, second);
        }
    }

    @Test
    void expiresWorkspaceAcrossStoresAndEnforcesPersistentWriteQuota() throws Exception {
        var visitor = enroll();
        try {
            String id = workspace(visitor);
            http.perform(post("/api/experiments").cookie(visitor).header("X-Lab-Workspace", "browser")
                    .contentType("application/json").content("""
                        {"scenario":"NORMAL","mode":"PROTECTED","sku":"SIGNAL","quantity":1}
                        """)).andExpect(status().isCreated());
            sql.update("UPDATE public_demo_sessions SET mutations=60 WHERE workspace=?", id);
            http.perform(delete("/api/demo").cookie(visitor).header("X-Lab-Workspace", "browser"))
                    .andExpect(status().isTooManyRequests());
            expire(visitor);
            http.perform(get("/api/experiments").cookie(visitor)).andExpect(status().isPreconditionRequired());
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM experiments WHERE workspace=?", Integer.class, id)).isZero();
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM demo_orders WHERE workspace=?", Integer.class, id)).isZero();
        } finally {
            expire(visitor);
        }
    }

    private Cookie enroll() throws Exception {
        var response = http.perform(get("/api/session")).andExpect(status().isNoContent()).andReturn().getResponse();
        var header = response.getHeader(HttpHeaders.SET_COOKIE);
        assertThat(header).contains("Secure", "HttpOnly", "SameSite=Strict", "Max-Age=86400");
        return new Cookie("__Host-retriova", header.substring(header.indexOf('=') + 1, header.indexOf(';')));
    }

    private String workspace(Cookie cookie) { return cookie.getValue().split("\\.")[0]; }

    private void expire(Cookie... cookies) {
        for (var cookie : cookies) sql.update("UPDATE public_demo_sessions SET expires_at=0 WHERE workspace=?", workspace(cookie));
        maintenance.purgeExpired();
    }
}

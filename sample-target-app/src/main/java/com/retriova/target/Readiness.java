package com.retriova.target;

import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class Readiness {
    private final JdbcTemplate sql;

    Readiness(JdbcTemplate sql) { this.sql = sql; }

    @GetMapping("/healthz")
    ResponseEntity<Void> health() {
        try {
            sql.queryForObject("SELECT 1", Integer.class);
            return ResponseEntity.ok().build();
        } catch (RuntimeException failure) {
            return ResponseEntity.status(503).build();
        }
    }
}

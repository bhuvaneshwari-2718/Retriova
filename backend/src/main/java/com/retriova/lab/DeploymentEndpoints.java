package com.retriova.lab;

import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class DeploymentEndpoints {
    private final JdbcTemplate sql;
    private final MongoTemplate mongo;

    DeploymentEndpoints(JdbcTemplate sql, MongoTemplate mongo) { this.sql = sql; this.mongo = mongo; }

    @GetMapping("/api/session")
    ResponseEntity<Void> session() { return ResponseEntity.noContent().build(); }

    @GetMapping("/healthz")
    ResponseEntity<Void> health() {
        try {
            sql.queryForObject("SELECT 1", Integer.class);
            mongo.executeCommand("{ping:1}");
            return ResponseEntity.ok().build();
        } catch (RuntimeException failure) {
            return ResponseEntity.status(503).build();
        }
    }
}

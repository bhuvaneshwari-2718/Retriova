CREATE TABLE experiments (
    id CHAR(36) NOT NULL,
    workspace CHAR(36) NOT NULL,
    scenario VARCHAR(32) NOT NULL,
    mode VARCHAR(16) NOT NULL,
    sku VARCHAR(32) NOT NULL,
    quantity INT NOT NULL,
    state VARCHAR(16) NOT NULL,
    attempts INT NOT NULL,
    recorded_orders INT NOT NULL,
    prevented INT NOT NULL,
    duration_ms BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY experiment_scope (workspace, id),
    INDEX experiment_history (workspace, created_at)
);

CREATE TABLE demo_orders (
    id BIGINT NOT NULL AUTO_INCREMENT,
    workspace CHAR(36) NOT NULL,
    experiment_id CHAR(36),
    request_scope VARCHAR(64) NOT NULL,
    request_key VARCHAR(80) CHARACTER SET ascii COLLATE ascii_bin,
    sku VARCHAR(32) NOT NULL,
    quantity INT NOT NULL,
    total_cents INT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY order_idempotency (workspace, request_scope, request_key),
    CONSTRAINT order_experiment_fk FOREIGN KEY (workspace, experiment_id)
        REFERENCES experiments (workspace, id)
);

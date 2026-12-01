CREATE TABLE target_orders (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  workspace CHAR(36) NOT NULL,
  run_id CHAR(36) NOT NULL,
  mode VARCHAR(12) NOT NULL,
  idem_key VARCHAR(80) CHARACTER SET ascii COLLATE ascii_bin,
  sku VARCHAR(32) NOT NULL,
  quantity INT NOT NULL,
  UNIQUE KEY target_idempotency (workspace, run_id, mode, idem_key),
  INDEX target_verification (workspace, run_id, mode, id)
);

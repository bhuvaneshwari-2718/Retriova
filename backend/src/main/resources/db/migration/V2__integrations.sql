CREATE TABLE integrations (
  id CHAR(36) PRIMARY KEY,
  workspace CHAR(36) NOT NULL,
  name VARCHAR(80) NOT NULL,
  description VARCHAR(240) NOT NULL,
  target VARCHAR(24) NOT NULL,
  base_url VARCHAR(200) NOT NULL,
  active BOOLEAN NOT NULL,
  connection VARCHAR(20) NOT NULL,
  UNIQUE KEY integration_scope (workspace, id),
  INDEX integrations_list (workspace, active, name)
);
CREATE TABLE api_test_profiles (
  id CHAR(36) PRIMARY KEY,
  workspace CHAR(36) NOT NULL,
  integration_id CHAR(36) NOT NULL,
  name VARCHAR(80) NOT NULL,
  method VARCHAR(8) NOT NULL,
  path VARCHAR(160) NOT NULL,
  request_json TEXT NOT NULL,
  test_label VARCHAR(80) NOT NULL,
  key_header VARCHAR(40) NOT NULL,
  active BOOLEAN NOT NULL,
  UNIQUE KEY profile_scope (workspace, integration_id, id),
  CONSTRAINT profile_integration FOREIGN KEY (workspace, integration_id) REFERENCES integrations (workspace, id)
);
CREATE TABLE connected_runs (
  id CHAR(36) PRIMARY KEY,
  workspace CHAR(36) NOT NULL,
  integration_id CHAR(36) NOT NULL,
  profile_id CHAR(36) NOT NULL,
  integration_name VARCHAR(80) NOT NULL,
  profile_name VARCHAR(80) NOT NULL,
  scenario VARCHAR(32) NOT NULL,
  mode VARCHAR(16) NOT NULL,
  execution VARCHAR(16) NOT NULL,
  verification VARCHAR(16) NOT NULL,
  attempts INT NOT NULL,
  expected_records INT,
  verified_records INT,
  duplicates INT NOT NULL,
  prevented INT NOT NULL,
  duration_ms BIGINT NOT NULL,
  created_at DATETIME(6) NOT NULL,
  evidence TEXT NOT NULL,
  INDEX connected_history (workspace, created_at, id),
  INDEX connected_integration_history (workspace, integration_id, created_at, id),
  CONSTRAINT connected_profile FOREIGN KEY (workspace, integration_id, profile_id)
    REFERENCES api_test_profiles (workspace, integration_id, id)
);

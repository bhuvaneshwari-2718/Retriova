CREATE TABLE public_demo_sessions (
    workspace CHAR(36) PRIMARY KEY,
    expires_at BIGINT NOT NULL,
    mutations INT NOT NULL DEFAULT 0,
    INDEX public_demo_expiry (expires_at)
);

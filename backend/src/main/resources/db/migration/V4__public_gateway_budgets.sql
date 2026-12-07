CREATE TABLE public_demo_budgets (
    action VARCHAR(24) PRIMARY KEY,
    window_minute BIGINT NOT NULL,
    used_count INT NOT NULL
);
INSERT INTO public_demo_budgets VALUES ('enrollment',0,0), ('mutation',0,0);

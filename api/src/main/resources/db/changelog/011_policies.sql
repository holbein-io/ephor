CREATE TABLE policies (
    id SERIAL PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    reason TEXT NOT NULL,
    effect VARCHAR(50) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    cve_ids TEXT[],
    package_names TEXT[],
    severities TEXT[],
    tiers TEXT[],
    fix_available BOOLEAN,
    namespaces TEXT[],
    workload_labels JSONB,
    images TEXT[],
    wake_kev_listed BOOLEAN NOT NULL DEFAULT FALSE,
    wake_epss_at_least DOUBLE PRECISION,
    wake_fix_available BOOLEAN NOT NULL DEFAULT FALSE,
    expires_on DATE,
    created_by VARCHAR(255),
    created_at TIMESTAMPTZ DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ DEFAULT CURRENT_TIMESTAMP
);

ALTER TABLE vulnerability_instances ADD COLUMN policy_id INTEGER REFERENCES policies(id);

CREATE INDEX idx_instances_policy ON vulnerability_instances(policy_id) WHERE policy_id IS NOT NULL;

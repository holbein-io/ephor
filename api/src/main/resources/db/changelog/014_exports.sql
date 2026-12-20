-- One row per record and export target (ADR-011). record_id has no foreign key: a deleted
-- policy still has an issue that gets a last comment.
CREATE TABLE exports (
    id SERIAL PRIMARY KEY,
    target VARCHAR(100) NOT NULL,
    record_type VARCHAR(50) NOT NULL,
    record_id BIGINT NOT NULL,
    issue_key VARCHAR(100),
    state VARCHAR(20) NOT NULL DEFAULT 'pending',
    attempts INTEGER NOT NULL DEFAULT 0,
    last_error TEXT,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    pending_comments TEXT[] NOT NULL DEFAULT '{}',
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (target, record_type, record_id)
);

CREATE INDEX idx_exports_record ON exports(record_type, record_id);
CREATE INDEX idx_exports_due ON exports(next_attempt_at) WHERE state = 'pending';

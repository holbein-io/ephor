-- The issue tracker owns assignee, deadline and progress (ADR-009).
DROP TABLE remediation_comments;
DROP TABLE known_users;

UPDATE remediations SET status = CASE
    WHEN status IN ('planned', 'in_progress') THEN 'open'
    WHEN status = 'completed' AND completion_method = 'auto_resolved' THEN 'verified'
    ELSE 'closed' END;

ALTER TABLE remediations RENAME COLUMN completed_at TO closed_at;
ALTER TABLE remediations
    ALTER COLUMN status SET DEFAULT 'open',
    DROP COLUMN assigned_to,
    DROP COLUMN target_date,
    DROP COLUMN priority,
    DROP COLUMN completion_method,
    DROP COLUMN completed_by;

ALTER TABLE triage_decisions
    DROP COLUMN assigned_to,
    DROP COLUMN target_date;

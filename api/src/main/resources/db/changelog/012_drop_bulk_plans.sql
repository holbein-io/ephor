-- Policies replace bulk plans (ADR-013).
DROP TABLE IF EXISTS triage_bulk_operations;
DROP TABLE IF EXISTS triage_bulk_plans;

UPDATE triage_preparations SET prep_status = 'pending' WHERE prep_status = 'bulk_candidate';

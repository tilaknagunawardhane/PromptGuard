-- =====================================================================
-- V2: record HOW each gateway request ended.
-- This is our first change to an EXISTING schema. We never edit V1 (it has
-- already run on your database); we add a new numbered file instead.
-- Flyway sees V2 hasn't run yet and runs it once on the next startup.
-- =====================================================================

-- COMPLETED = AI answered, BLOCKED = policy refused, FAILED = AI provider error.
-- DEFAULT 'COMPLETED' fills the column for any rows that already exist,
-- so NOT NULL can be applied safely.
ALTER TABLE audit_logs ADD COLUMN outcome VARCHAR(20) NOT NULL DEFAULT 'COMPLETED';

-- Short technical reason for FAILED requests (never prompt content).
ALTER TABLE audit_logs ADD COLUMN error_message VARCHAR(500);

CREATE INDEX idx_audit_logs_outcome ON audit_logs (outcome);

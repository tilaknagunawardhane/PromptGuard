-- =====================================================================
-- V4: prompt-injection rule, response redaction count, cache hits
-- =====================================================================

-- New detector type → new policy rule. Default BLOCK: an injection attempt is an attack,
-- not data to hide.
INSERT INTO policy_rules (detector_type, action) VALUES ('PROMPT_INJECTION', 'BLOCK');

-- How many sensitive values were removed from the AI's ANSWER (response scanning).
ALTER TABLE audit_logs ADD COLUMN response_redactions INT NOT NULL DEFAULT 0;

-- TRUE when the answer came from the Redis cache instead of an AI provider (cost 0).
ALTER TABLE audit_logs ADD COLUMN cache_hit BOOLEAN NOT NULL DEFAULT FALSE;

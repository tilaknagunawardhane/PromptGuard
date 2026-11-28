-- =====================================================================
-- V3: team-level usage tracking + custom company keywords
-- =====================================================================

-- 1) Remember WHICH TEAM paid for each request, at the moment it happened.
--    Why not just join audit_logs → app_users → team? Because users change teams.
--    If Nimal moves from Support to Sales, last month's Support spending must
--    stay with Support. Storing a snapshot ("denormalizing") keeps history correct
--    and makes budget queries fast (no join needed).
ALTER TABLE audit_logs ADD COLUMN team_id BIGINT REFERENCES teams (id);

-- Best-effort backfill for rows written before this migration: use the user's current team.
UPDATE audit_logs a
SET team_id = u.team_id
FROM app_users u
WHERE a.user_id = u.id;

-- Budget checks ask "team X since the 1st of the month": an index on exactly
-- (team_id, created_at) answers that without scanning the whole table.
CREATE INDEX idx_audit_logs_team_created ON audit_logs (team_id, created_at);

-- 2) Company-specific sensitive words ("Project Falcon", a client's name...).
CREATE TABLE custom_keywords (
    id          BIGSERIAL PRIMARY KEY,
    keyword     VARCHAR(100) NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- Unique ignoring case: "Falcon" and "falcon" are the same keyword.
-- An index on an EXPRESSION (LOWER(keyword)), not just a column.
CREATE UNIQUE INDEX uq_custom_keywords_lower ON custom_keywords (LOWER(keyword));

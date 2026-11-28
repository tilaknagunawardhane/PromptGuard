-- =====================================================================
-- V1: initial schema
-- Flyway runs this file ONCE, on the first startup, and records that in
-- its own table (flyway_schema_history). Never edit this file after it
-- has run: create V2__something.sql instead.
-- File name format:  V<version>__<description>.sql   (two underscores)
-- =====================================================================

-- One team = one department (Engineering, Sales...). Budgets are per team.
CREATE TABLE teams (
    id                  BIGSERIAL PRIMARY KEY,          -- auto-increment 64-bit number
    name                VARCHAR(100)   NOT NULL UNIQUE,
    monthly_budget_usd  NUMERIC(12, 4) NOT NULL DEFAULT 0, -- exact decimal: never FLOAT for money
    created_at          TIMESTAMPTZ    NOT NULL DEFAULT now()
);

-- People who use the gateway.
CREATE TABLE app_users (
    id             BIGSERIAL PRIMARY KEY,
    email          VARCHAR(255) NOT NULL UNIQUE,
    full_name      VARCHAR(150) NOT NULL,
    password_hash  VARCHAR(255),                       -- BCrypt hash (Phase 2), never plain text
    api_key_hash   VARCHAR(255) UNIQUE,                -- hash of the user's gateway API key
    role           VARCHAR(30)  NOT NULL,              -- EMPLOYEE, TEAM_ADMIN, COMPLIANCE_OFFICER, ADMIN
    team_id        BIGINT REFERENCES teams (id),       -- foreign key: which team the user belongs to
    active         BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- What to do with each kind of sensitive data. One row per detector type.
CREATE TABLE policy_rules (
    id             BIGSERIAL PRIMARY KEY,
    detector_type  VARCHAR(30) NOT NULL UNIQUE,        -- EMAIL, PHONE, CREDIT_CARD, API_KEY, NATIONAL_ID, CUSTOM_KEYWORD
    action         VARCHAR(10) NOT NULL,               -- ALLOW, MASK, BLOCK
    enabled        BOOLEAN     NOT NULL DEFAULT TRUE,
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- One row per request that went through the gateway.
CREATE TABLE audit_logs (
    id                 BIGSERIAL PRIMARY KEY,
    user_id            BIGINT REFERENCES app_users (id),
    decision           VARCHAR(10)    NOT NULL,        -- ALLOW, MASK, BLOCK (overall result)
    masked_prompt      TEXT,                           -- the prompt AFTER masking: never store raw secrets
    detection_count    INT            NOT NULL DEFAULT 0,
    provider           VARCHAR(50),                    -- openai, anthropic, mock...
    model              VARCHAR(100),
    prompt_tokens      INT,
    completion_tokens  INT,
    cost_usd           NUMERIC(12, 6),
    latency_ms         BIGINT,
    created_at         TIMESTAMPTZ    NOT NULL DEFAULT now()
);

-- Indexes make common searches fast ("all logs for user X", "logs this month").
CREATE INDEX idx_app_users_team       ON app_users (team_id);
CREATE INDEX idx_audit_logs_user      ON audit_logs (user_id);
CREATE INDEX idx_audit_logs_created   ON audit_logs (created_at);

-- Sensible default policy so the gateway is safe out of the box.
INSERT INTO policy_rules (detector_type, action) VALUES
    ('EMAIL',          'MASK'),
    ('PHONE',          'MASK'),
    ('CREDIT_CARD',    'BLOCK'),
    ('API_KEY',        'BLOCK'),
    ('NATIONAL_ID',    'MASK'),
    ('CUSTOM_KEYWORD', 'MASK');

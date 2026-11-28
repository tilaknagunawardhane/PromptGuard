-- =====================================================================
-- V5: dashboard login sessions
-- After a successful email + password login, the user gets a session token
-- (pgs_...). Like API keys, only its SHA-256 hash is stored.
-- =====================================================================

CREATE TABLE user_sessions (
    id          BIGSERIAL PRIMARY KEY,
    user_id     BIGINT      NOT NULL REFERENCES app_users (id) ON DELETE CASCADE,
    token_hash  VARCHAR(64) NOT NULL UNIQUE,   -- SHA-256 hex of the token: never the token itself
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at  TIMESTAMPTZ NOT NULL
);

-- The hourly cleanup job deletes expired sessions: "WHERE expires_at < now()" uses this index.
CREATE INDEX idx_user_sessions_expires ON user_sessions (expires_at);

-- KitchenSync auth-service: refresh_tokens (spec §3.2 / §4.1.1 token-tweeluik).
-- Alleen de SHA-256-hash van het token wordt bewaard — een gelekte database levert
-- geen bruikbare tokens op. Bound aan user_id + household_id (tenant-bewaking):
-- een token uitgegeven voor huishouden A levert geen access-token voor huishouden B op.

CREATE TABLE refresh_tokens (
    id           UUID PRIMARY KEY,
    user_id      UUID         NOT NULL REFERENCES users (id),
    household_id UUID         NOT NULL REFERENCES households (id),
    token_hash   VARCHAR(64)  NOT NULL UNIQUE,
    expires_at   TIMESTAMPTZ  NOT NULL,
    revoked_at   TIMESTAMPTZ,
    created_at   TIMESTAMPTZ  NOT NULL
);

-- Hotpath refresh: lookup op hash; sweep op expires_at.
CREATE INDEX idx_refresh_tokens_hash ON refresh_tokens (token_hash);
CREATE INDEX idx_refresh_tokens_user_hh ON refresh_tokens (user_id, household_id);
CREATE INDEX idx_refresh_tokens_expires ON refresh_tokens (expires_at);

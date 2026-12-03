-- API tokens (SPEC §13.6): a machine client (e.g. n8n) acts as a user on /api/v1 with
-- "Authorization: Bearer nx_…". Only the SHA-256 of the token is stored; the token is shown once.
-- Every token expires; revoking deletes the row.

CREATE TABLE api_token (
    id           bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id      bigint      NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    name         text        NOT NULL CHECK (length(name) BETWEEN 1 AND 100),
    token_hash   text        NOT NULL UNIQUE CHECK (token_hash ~ '^[0-9a-f]{64}$'),
    created_by   bigint      REFERENCES app_user (id) ON DELETE SET NULL,
    created_at   timestamptz NOT NULL,
    expires_at   timestamptz NOT NULL,
    last_used_at timestamptz
);

CREATE INDEX api_token_user_idx ON api_token (user_id);
CREATE INDEX api_token_expires_idx ON api_token (expires_at);

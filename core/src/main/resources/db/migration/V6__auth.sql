-- Authentication and sessions (SPEC §5.1, §13). Tokens and codes are stored only as SHA-256
-- hashes (lower-case hex).

-- TOTP: key version of the encrypted secret (for later key rotation) and the last accepted
-- time step, so that a code cannot be used twice (deliberate addition to SPEC §5.1).
ALTER TABLE app_user
    ADD COLUMN totp_key_version smallint,
    ADD COLUMN totp_last_step   bigint,
    ADD CONSTRAINT app_user_totp_check
        CHECK (NOT totp_enabled OR (totp_secret IS NOT NULL AND totp_key_version IS NOT NULL));

CREATE TABLE recovery_code (
    id        bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id   bigint      NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    code_hash text        NOT NULL UNIQUE CHECK (code_hash ~ '^[0-9a-f]{64}$'),
    used_at   timestamptz
);

CREATE INDEX recovery_code_user_idx ON recovery_code (user_id);

CREATE TABLE session (
    id_hash             text        PRIMARY KEY CHECK (id_hash ~ '^[0-9a-f]{64}$'),
    user_id             bigint      NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    created_at          timestamptz NOT NULL,
    last_seen_at        timestamptz NOT NULL,
    expires_at          timestamptz NOT NULL,
    ip_hash             text,
    user_agent          text        CHECK (length(user_agent) <= 256),
    mfa_verified        boolean     NOT NULL DEFAULT false,
    reauth_at           timestamptz,
    -- TOTP secret during setup, encrypted like app_user.totp_secret (addition to SPEC §5.1)
    pending_totp_secret bytea
);

CREATE INDEX session_user_idx ON session (user_id);
CREATE INDEX session_expires_idx ON session (expires_at);

CREATE TABLE one_time_token (
    token_hash text        PRIMARY KEY CHECK (token_hash ~ '^[0-9a-f]{64}$'),
    user_id    bigint      NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    purpose    text        NOT NULL CHECK (purpose IN ('invite', 'password_reset', 'email_change', 'preview')),
    target_id  bigint,
    created_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL,
    used_at    timestamptz
);

CREATE INDEX one_time_token_user_idx ON one_time_token (user_id, purpose);
CREATE INDEX one_time_token_expires_idx ON one_time_token (expires_at);

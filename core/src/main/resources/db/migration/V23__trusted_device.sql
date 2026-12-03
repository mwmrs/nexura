-- Trusted devices (SPEC §13.2): a browser where the user confirmed the second factor and chose
-- "trust this device" skips the TOTP step (never the password) until expires_at. The token is only
-- in the cookie, here its SHA-256. The expiry is fixed when the device is trusted, using it does
-- not extend it.

CREATE TABLE trusted_device (
    id_hash      text        PRIMARY KEY CHECK (id_hash ~ '^[0-9a-f]{64}$'),
    user_id      bigint      NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    created_at   timestamptz NOT NULL,
    expires_at   timestamptz NOT NULL,
    last_used_at timestamptz,
    user_agent   text        CHECK (length(user_agent) <= 256)
);

CREATE INDEX trusted_device_user_idx ON trusted_device (user_id);
CREATE INDEX trusted_device_expires_idx ON trusted_device (expires_at);

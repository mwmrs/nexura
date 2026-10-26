-- Baseline schema. Runs as the migration role, which owns schema "nexura".
-- The application role (${appRole}) gets DML only, never DDL.

ALTER DEFAULT PRIVILEGES IN SCHEMA nexura
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO ${appRole};
ALTER DEFAULT PRIVILEGES IN SCHEMA nexura
    GRANT USAGE, SELECT ON SEQUENCES TO ${appRole};

CREATE TABLE setting (
    key        text        PRIMARY KEY,
    value      jsonb       NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT now(),
    updated_by bigint      -- FK to app_user follows with the user model (M1)
);

-- Security audit log: append-only for the application role.
CREATE TABLE security_event (
    id          bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    occurred_at timestamptz NOT NULL DEFAULT now(),
    type        text        NOT NULL,
    user_id     bigint,     -- FK to app_user follows with the user model (M1)
    ip_hash     text,
    details     jsonb       NOT NULL DEFAULT '{}'::jsonb
);

CREATE INDEX security_event_occurred_at_idx ON security_event (occurred_at DESC);
CREATE INDEX security_event_user_idx ON security_event (user_id, occurred_at DESC);

REVOKE UPDATE, DELETE, TRUNCATE ON security_event FROM ${appRole};

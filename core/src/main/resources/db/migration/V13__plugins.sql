-- Plugins (SPEC §12): one row per installed plugin with its state and settings. Rows are created at
-- startup from the descriptors; a row of a plugin that is no longer installed is kept and ignored.
CREATE TABLE plugin (
    id          text        PRIMARY KEY,
    enabled     boolean     NOT NULL,
    settings    jsonb       NOT NULL DEFAULT '{}'::jsonb,
    version     bigint      NOT NULL DEFAULT 0,
    updated_at  timestamptz NOT NULL DEFAULT now(),
    updated_by  bigint      REFERENCES app_user (id) ON DELETE SET NULL,
    CONSTRAINT plugin_id_format CHECK (id ~ '^[a-z][a-z0-9]*(-[a-z0-9]+)*$')
);

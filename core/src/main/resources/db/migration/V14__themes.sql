-- Theme settings (SPEC §10.4): one row per theme whose settings were saved in the admin. The
-- active theme stays in setting 'theme.active'. Rows of themes that are no longer installed are
-- kept and ignored, so the settings come back when the theme is installed again.
CREATE TABLE theme (
    name        text        PRIMARY KEY,
    settings    jsonb       NOT NULL DEFAULT '{}'::jsonb,
    version     bigint      NOT NULL DEFAULT 0,
    updated_at  timestamptz NOT NULL DEFAULT now(),
    updated_by  bigint      REFERENCES app_user (id) ON DELETE SET NULL,
    CONSTRAINT theme_name_format CHECK (name ~ '^[a-z0-9]+(-[a-z0-9]+)*$')
);

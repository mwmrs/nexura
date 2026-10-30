-- Autosave of the editor (SPEC §5.2): exactly one intermediate state per user and content item,
-- no history. Saving the content discards the user's autosave.

CREATE TABLE content_autosave (
    content_id bigint      NOT NULL REFERENCES content (id) ON DELETE CASCADE,
    user_id    bigint      NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    title      text        NOT NULL,
    excerpt    text,
    body       jsonb,
    updated_at timestamptz NOT NULL,
    PRIMARY KEY (content_id, user_id)
);

CREATE INDEX content_autosave_user_idx ON content_autosave (user_id);

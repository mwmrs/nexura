-- Liveblogs (SPEC §12): entries of posts with the format liveblog. Written only through the
-- plugin's native SQL.
CREATE TABLE plg_liveblog_blog (
    content_id bigint      PRIMARY KEY REFERENCES content (id) ON DELETE CASCADE,
    -- set while the liveblog is closed: no new entries
    closed_at  timestamptz,
    closed_by  bigint      REFERENCES app_user (id) ON DELETE SET NULL,
    -- the change counter of this liveblog; every change takes the next value while it holds the
    -- row lock, so the numbers follow the commit order (Last-Event-ID of the stream)
    last_seq   bigint      NOT NULL DEFAULT 0 CHECK (last_seq >= 0)
);

CREATE TABLE plg_liveblog_entry (
    id          bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    content_id  bigint      NOT NULL REFERENCES plg_liveblog_blog (content_id) ON DELETE CASCADE,
    user_id     bigint      REFERENCES app_user (id) ON DELETE SET NULL,
    -- the display name when the entry was posted; survives renames and deleted users
    author_name text        NOT NULL CHECK (char_length(author_name) BETWEEN 1 AND 200),
    -- plain text; emptied when the entry is deleted, the row stays as a marker for the stream
    body        text        NOT NULL CHECK (char_length(body) <= 20000),
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz,
    deleted_at  timestamptz,
    -- the liveblog's change counter at the last change of this entry
    seq         bigint      NOT NULL,
    CHECK ((deleted_at IS NULL) = (body <> ''))
);

CREATE INDEX plg_liveblog_entry_seq_idx ON plg_liveblog_entry (content_id, seq);
CREATE INDEX plg_liveblog_entry_live_idx ON plg_liveblog_entry (content_id, created_at DESC, id DESC)
    WHERE deleted_at IS NULL;
CREATE INDEX plg_liveblog_entry_user_idx ON plg_liveblog_entry (user_id);

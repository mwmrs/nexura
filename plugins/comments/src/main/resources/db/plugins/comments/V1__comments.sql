-- Comments (SPEC §5.2, §9). Written only through the plugin's native SQL.
CREATE TABLE plg_comments_comment (
    id           bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    content_id   bigint      NOT NULL REFERENCES content (id) ON DELETE CASCADE,
    parent_id    bigint      REFERENCES plg_comments_comment (id) ON DELETE CASCADE,
    -- 0 for top-level comments; a reply is one deeper than its parent
    depth        smallint    NOT NULL DEFAULT 0 CHECK (depth >= 0),
    user_id      bigint      REFERENCES app_user (id) ON DELETE SET NULL,
    -- the display name when the comment was written; survives renames and deleted users
    author_name  text        NOT NULL CHECK (char_length(author_name) BETWEEN 1 AND 200),
    -- only for imported comments (M7); never set for signed-in users
    author_email text,
    author_url   text,
    body         text        NOT NULL CHECK (char_length(body) BETWEEN 1 AND 20000),
    status       text        NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'approved', 'spam', 'trash')),
    ip_hash      text,
    created_at   timestamptz NOT NULL DEFAULT now(),
    moderated_by bigint      REFERENCES app_user (id) ON DELETE SET NULL,
    moderated_at timestamptz
);

CREATE INDEX plg_comments_comment_content_idx ON plg_comments_comment (content_id, status, created_at);
CREATE INDEX plg_comments_comment_parent_idx ON plg_comments_comment (parent_id);
CREATE INDEX plg_comments_comment_user_idx ON plg_comments_comment (user_id, created_at);
CREATE INDEX plg_comments_comment_queue_idx ON plg_comments_comment (status, created_at DESC);

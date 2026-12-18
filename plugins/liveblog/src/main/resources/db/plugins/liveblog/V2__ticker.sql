-- Liveblog as a ticker (issue #127): an optional title and a label per entry. Labels come from the
-- plugin settings; the newest entries with a highlighted label form "Das Wichtigste in Kürze".
ALTER TABLE plg_liveblog_entry
    ADD COLUMN title text CHECK (char_length(title) BETWEEN 1 AND 200),
    ADD COLUMN label text CHECK (char_length(label) BETWEEN 1 AND 40);

-- a deleted entry keeps neither text nor title nor label
ALTER TABLE plg_liveblog_entry
    ADD CHECK (deleted_at IS NULL OR (title IS NULL AND label IS NULL));

CREATE INDEX plg_liveblog_entry_label_idx ON plg_liveblog_entry (content_id, created_at DESC, id DESC)
    WHERE deleted_at IS NULL AND label IS NOT NULL;

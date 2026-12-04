-- AI alternative texts (SPEC §11, #101). ai_allowed: an admin or editor allows sending the image to
-- the AI provider; existing media start without it. alt_ai: the alternative text is an unedited AI
-- suggestion; it is shown to visitors and dropped as soon as a person changes the text.

ALTER TABLE media
    ADD COLUMN ai_allowed boolean NOT NULL DEFAULT false,
    ADD COLUMN alt_ai     boolean NOT NULL DEFAULT false,
    ADD CONSTRAINT media_alt_ai_check CHECK (NOT alt_ai OR coalesce(alt_text, '') <> '');

-- Images that a run may still describe.
CREATE INDEX media_ai_candidate_idx ON media (id)
    WHERE ai_allowed AND deleted_at IS NULL AND coalesce(alt_text, '') = '';

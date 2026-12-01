-- Redirects to content (SPEC §5.3, #70): the address is worked out per request and only for viewers who
-- may read the content, so the row does not reveal its slug. A redirect has exactly one target, 410 none.
ALTER TABLE redirect ADD COLUMN content_id bigint REFERENCES content (id) ON DELETE CASCADE;
CREATE INDEX redirect_content_idx ON redirect (content_id);
ALTER TABLE redirect DROP CONSTRAINT redirect_check;
ALTER TABLE redirect ADD CONSTRAINT redirect_target_check
    CHECK (num_nonnulls(target_path, content_id) = CASE WHEN status_code = 410 THEN 0 ELSE 1 END);

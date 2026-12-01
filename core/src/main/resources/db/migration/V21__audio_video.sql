-- Audio and video (SPEC §11). Like PDFs they are stored unchanged and have no dimensions.

ALTER TABLE media DROP CONSTRAINT media_mime_type_check;
ALTER TABLE media ADD CONSTRAINT media_mime_type_check
    CHECK (mime_type IN ('image/jpeg', 'image/png', 'image/gif', 'image/webp', 'application/pdf',
                         'audio/mpeg', 'audio/mp4', 'video/mp4', 'video/webm'));

ALTER TABLE media DROP CONSTRAINT media_check;
ALTER TABLE media ADD CONSTRAINT media_dimensions_check
    CHECK (CASE WHEN mime_type LIKE 'image/%' THEN width IS NOT NULL AND height IS NOT NULL
                ELSE width IS NULL AND height IS NULL END);

-- Uploads of large audio and video files in parts (SPEC §11, #71). The ID becomes the public ID of
-- the medium and is part of its storage key. The type and the S3 upload exist once the first part
-- passed the signature check. A claim serialises completing, aborting and cleaning up. media_id is
-- set with the medium in one transaction, so that completing can be repeated.

CREATE TABLE media_upload (
    id           uuid        PRIMARY KEY,
    user_id      bigint      REFERENCES app_user (id) ON DELETE SET NULL,
    filename     text        NOT NULL,
    caption      text,
    visibility   text        NOT NULL CHECK (visibility IN ('public', 'protected')),
    size_bytes   bigint      NOT NULL CHECK (size_bytes > 0),
    mime_type    text,
    s3_upload_id text,
    claim        uuid,
    claimed_at   timestamptz,
    media_id     bigint      REFERENCES media (id) ON DELETE CASCADE,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    CHECK ((mime_type IS NULL) = (s3_upload_id IS NULL)),
    CHECK ((claim IS NULL) = (claimed_at IS NULL))
);

CREATE INDEX media_upload_user_idx ON media_upload (user_id);
CREATE INDEX media_upload_updated_idx ON media_upload (updated_at);
CREATE INDEX media_upload_media_idx ON media_upload (media_id);

CREATE TABLE media_upload_part (
    upload_id   uuid    NOT NULL REFERENCES media_upload (id) ON DELETE CASCADE,
    part_number integer NOT NULL CHECK (part_number > 0),
    etag        text    NOT NULL,
    PRIMARY KEY (upload_id, part_number)
);

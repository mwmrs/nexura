-- Media (SPEC §5.2, §11). The files live in the private bucket under storage_key; this table holds
-- their metadata. sha256 is the hash of the uploaded bytes and finds duplicates; it is not unique,
-- because a duplicate the uploader may not see becomes a medium of its own. Media are deleted
-- softly (deleted_at). version is the optimistic lock of the admin (ETag).

CREATE TABLE media (
    id                bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id         uuid        NOT NULL UNIQUE,
    storage_key       text        NOT NULL UNIQUE,
    original_filename text        NOT NULL,
    mime_type         text        NOT NULL
                                  CHECK (mime_type IN ('image/jpeg', 'image/png', 'image/gif', 'image/webp',
                                                       'application/pdf')),
    size_bytes        bigint      NOT NULL CHECK (size_bytes > 0),
    sha256            text        NOT NULL CHECK (sha256 ~ '^[0-9a-f]{64}$'),
    width             integer     CHECK (width > 0),
    height            integer     CHECK (height > 0),
    alt_text          text,
    caption           text,
    visibility        text        NOT NULL DEFAULT 'public' CHECK (visibility IN ('public', 'protected')),
    uploaded_by       bigint      REFERENCES app_user (id) ON DELETE SET NULL,
    version           bigint      NOT NULL DEFAULT 0,
    created_at        timestamptz NOT NULL DEFAULT now(),
    updated_at        timestamptz NOT NULL DEFAULT now(),
    deleted_at        timestamptz,
    -- Images have dimensions, PDFs do not.
    CHECK ((mime_type = 'application/pdf') = (width IS NULL AND height IS NULL))
);

CREATE INDEX media_sha256_idx ON media (sha256) WHERE deleted_at IS NULL;
CREATE INDEX media_listing_idx ON media (created_at DESC, id DESC) WHERE deleted_at IS NULL;
CREATE INDEX media_uploaded_by_idx ON media (uploaded_by);

-- Which content refers to which media (images, galleries, featured image). Derived from the
-- document on save (M4.3); basis for protected delivery and for refusing to delete used media.
CREATE TABLE content_media (
    content_id bigint NOT NULL REFERENCES content (id) ON DELETE CASCADE,
    media_id   bigint NOT NULL REFERENCES media (id),
    PRIMARY KEY (content_id, media_id)
);

CREATE INDEX content_media_media_idx ON content_media (media_id);

ALTER TABLE content
    ADD CONSTRAINT content_featured_media_fk FOREIGN KEY (featured_media_id) REFERENCES media (id);

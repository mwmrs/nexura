-- Author photo (SPEC §5.1): a public image from the media library, shown with the author's name.
ALTER TABLE app_user ADD COLUMN photo_media_id bigint REFERENCES media (id);

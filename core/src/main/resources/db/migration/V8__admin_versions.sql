-- Optimistic locking for the admin (SPEC §5.4, §14): terms, groups and users carry a version that
-- the API sends as ETag. For users only changes made through user management count; logins and
-- account actions do not bump it, so that an open admin form is not rejected for them.

ALTER TABLE term ADD COLUMN version bigint NOT NULL DEFAULT 0;
ALTER TABLE user_group ADD COLUMN version bigint NOT NULL DEFAULT 0;
ALTER TABLE app_user ADD COLUMN version bigint NOT NULL DEFAULT 0;

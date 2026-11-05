-- Menus and redirects are managed in the admin from M5.1 (SPEC §14, §15): both carry a version that
-- the API sends as ETag. A menu is saved as a whole, so its version also covers its items.

ALTER TABLE menu ADD COLUMN version bigint NOT NULL DEFAULT 0;
ALTER TABLE redirect ADD COLUMN version bigint NOT NULL DEFAULT 0;

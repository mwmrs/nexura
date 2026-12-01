-- Safe defaults (SPEC §6.2, §11): what does not say otherwise is not for guests. Existing rows stay as they are.
ALTER TABLE content ALTER COLUMN visibility SET DEFAULT 'members';
ALTER TABLE media ALTER COLUMN visibility SET DEFAULT 'protected';

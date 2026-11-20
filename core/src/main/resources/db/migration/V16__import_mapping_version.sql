-- Version of the target right after the import (SPEC §16.4, M7.3). A medium counts as untouched
-- while its version is still this one; then a second import run may update it. Null for records
-- that decide this differently (users: login and audit log; content: updated_by).
ALTER TABLE import_mapping ADD COLUMN target_version bigint;

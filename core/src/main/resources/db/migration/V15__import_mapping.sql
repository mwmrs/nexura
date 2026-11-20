-- Mapping of imported records to their Nexura counterparts (SPEC §5.3, §16.4). A second import
-- run finds what it created before and updates it instead of creating a duplicate. 'linked'
-- marks a record that existed in Nexura before the import (same username, e-mail or slug); the
-- importer refers to it but never changes it. target_id has no foreign key: it points into
-- different tables depending on source_type, and a mapping whose target was deleted counts as
-- missing.
CREATE TABLE import_mapping (
    source_system text        NOT NULL CHECK (source_system ~ '^[a-z][a-z0-9_]{0,31}$'),
    source_type   text        NOT NULL CHECK (source_type ~ '^[a-z][a-z0-9_]{0,31}$'),
    source_id     text        NOT NULL CHECK (length(source_id) BETWEEN 1 AND 200),
    target_id     bigint      NOT NULL,
    linked        boolean     NOT NULL DEFAULT false,
    imported_at   timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (source_system, source_type, source_id)
);

CREATE INDEX import_mapping_target_idx ON import_mapping (source_system, source_type, target_id);

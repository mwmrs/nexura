CREATE TABLE plg_fixture_note (
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    content_id bigint NOT NULL REFERENCES content (id) ON DELETE CASCADE
);

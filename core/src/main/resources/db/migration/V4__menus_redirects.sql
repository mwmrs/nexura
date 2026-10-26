-- Menus and redirects (SPEC §5.2, §5.3). Managed in the admin from M6; filled by seed data until then.

CREATE TABLE menu (
    id       bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name     text   NOT NULL UNIQUE,
    location text   UNIQUE   -- menu location declared by the theme; one menu per location
);

CREATE TABLE menu_item (
    id              bigint  GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    menu_id         bigint  NOT NULL REFERENCES menu (id) ON DELETE CASCADE,
    parent_id       bigint  REFERENCES menu_item (id) ON DELETE CASCADE,
    position        integer NOT NULL DEFAULT 0,
    label           text    NOT NULL,
    target_type     text    NOT NULL CHECK (target_type IN ('content', 'term', 'url')),
    target_id       bigint,
    url             text,
    open_in_new_tab boolean NOT NULL DEFAULT false,
    CHECK ((target_type = 'url') = (url IS NOT NULL)),
    CHECK ((target_type = 'url') = (target_id IS NULL))
);

CREATE INDEX menu_item_menu_idx ON menu_item (menu_id, parent_id, position);

CREATE TABLE redirect (
    id          bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    source_path text        NOT NULL UNIQUE CHECK (source_path LIKE '/%'),
    target_path text,
    status_code integer     NOT NULL CHECK (status_code IN (301, 302, 410)),
    hits        bigint      NOT NULL DEFAULT 0,
    created_at  timestamptz NOT NULL DEFAULT now(),
    CHECK ((status_code = 410) = (target_path IS NULL))
);

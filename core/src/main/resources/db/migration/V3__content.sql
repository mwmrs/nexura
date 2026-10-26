-- Content, ACL and taxonomies (SPEC §5.2). Autosave (M3), media (M4) and comments (M6) follow.

CREATE TABLE content (
    id                bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    type              text        NOT NULL CHECK (type IN ('post', 'page')),
    status            text        NOT NULL DEFAULT 'draft'
                                  CHECK (status IN ('draft', 'pending', 'scheduled', 'published', 'trash')),
    visibility        text        NOT NULL DEFAULT 'public'
                                  CHECK (visibility IN ('public', 'members', 'restricted')),
    acl_inherit       boolean     NOT NULL DEFAULT false,
    title             text        NOT NULL,
    slug              text        NOT NULL CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$'),
    excerpt           text,
    body              jsonb,
    body_legacy_html  text,
    author_id         bigint      NOT NULL REFERENCES app_user (id),
    parent_id         bigint      REFERENCES content (id),
    menu_order        integer     NOT NULL DEFAULT 0,
    layout            text        CHECK (layout ~ '^[a-z0-9]+(-[a-z0-9]+)*$'),
    featured_media_id bigint,     -- FK to media follows in M4
    comments_enabled  boolean     NOT NULL DEFAULT true,
    seo               jsonb       NOT NULL DEFAULT '{}'::jsonb,
    meta              jsonb       NOT NULL DEFAULT '{}'::jsonb,
    version           bigint      NOT NULL DEFAULT 0,
    updated_by        bigint      REFERENCES app_user (id),
    published_at      timestamptz,
    created_at        timestamptz NOT NULL DEFAULT now(),
    updated_at        timestamptz NOT NULL DEFAULT now(),
    -- Hierarchy and inheritance exist only for pages, and inheriting needs a parent.
    CHECK (type = 'page' OR (parent_id IS NULL AND NOT acl_inherit)),
    CHECK (NOT acl_inherit OR parent_id IS NOT NULL),
    CHECK (parent_id <> id),
    CHECK (status NOT IN ('scheduled', 'published') OR published_at IS NOT NULL)
);

CREATE UNIQUE INDEX content_post_slug_uq ON content (slug) WHERE type = 'post';
CREATE UNIQUE INDEX content_page_slug_uq ON content (parent_id, slug) NULLS NOT DISTINCT WHERE type = 'page';
CREATE INDEX content_listing_idx ON content (type, status, published_at DESC);
CREATE INDEX content_author_idx ON content (author_id);
CREATE INDEX content_parent_idx ON content (parent_id);

CREATE TABLE content_acl (
    id             bigint  GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    content_id     bigint  NOT NULL REFERENCES content (id) ON DELETE CASCADE,
    principal_type text    NOT NULL CHECK (principal_type IN ('user', 'group')),
    principal_id   bigint  NOT NULL,
    can_read       boolean NOT NULL DEFAULT true,
    can_write      boolean NOT NULL DEFAULT false,
    can_delete     boolean NOT NULL DEFAULT false,
    UNIQUE (content_id, principal_type, principal_id)
);

CREATE INDEX content_acl_principal_idx ON content_acl (principal_type, principal_id);

-- Effective access source (SPEC §6.2): a page with acl_inherit takes visibility and ACL from
-- its nearest ancestor without acl_inherit. Every other row is its own source. Content in a
-- parent cycle has no source and is therefore readable by nobody but admins and its owner.
CREATE VIEW content_access_source AS
WITH RECURSIVE chain (content_id, current_id, inherits) AS (
    SELECT id, id, acl_inherit FROM content
    UNION ALL
    SELECT chain.content_id, parent.id, parent.acl_inherit
    FROM chain
    JOIN content child ON child.id = chain.current_id
    JOIN content parent ON parent.id = child.parent_id
    WHERE chain.inherits
) CYCLE current_id SET is_cycle USING path
SELECT content_id, current_id AS source_id
FROM chain
WHERE NOT inherits AND NOT is_cycle;

-- The default privileges grant DML on new relations; a view is read-only for the application.
REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON content_access_source FROM ${appRole};

CREATE TABLE term (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    taxonomy    text   NOT NULL CHECK (taxonomy IN ('category', 'tag')),
    name        text   NOT NULL,
    slug        text   NOT NULL CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$'),
    description text,
    parent_id   bigint REFERENCES term (id) ON DELETE SET NULL,
    UNIQUE (taxonomy, slug)
);

CREATE TABLE content_term (
    content_id bigint NOT NULL REFERENCES content (id) ON DELETE CASCADE,
    term_id    bigint NOT NULL REFERENCES term (id) ON DELETE CASCADE,
    PRIMARY KEY (content_id, term_id)
);

CREATE INDEX content_term_term_idx ON content_term (term_id);

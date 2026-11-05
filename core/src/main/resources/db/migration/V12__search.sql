-- Full-text search (SPEC §8.1, M5.2). The vectors live in their own table, so loading content
-- never loads them. A trigger keeps them current for every writer; the application rebuilds them
-- at startup when the text search configuration (from site.locale) changes.

-- The text search configuration of index and queries, set by the application (SearchIndex).
CREATE TABLE search_config (
    id     boolean PRIMARY KEY DEFAULT true CHECK (id),
    config text    NOT NULL DEFAULT 'simple'
);

INSERT INTO search_config DEFAULT VALUES;

REVOKE INSERT, DELETE, TRUNCATE ON search_config FROM ${appRole};

CREATE TABLE content_search (
    content_id bigint   PRIMARY KEY REFERENCES content (id) ON DELETE CASCADE,
    vector     tsvector NOT NULL
);

CREATE INDEX content_search_vector_idx ON content_search USING gin (vector);

CREATE FUNCTION search_config() RETURNS regconfig
    LANGUAGE sql STABLE
    SET search_path = nexura, pg_catalog
AS $$
    SELECT config::regconfig FROM search_config
$$;

-- Any user input is a valid query: websearch syntax never raises an error.
CREATE FUNCTION search_query(query text) RETURNS tsquery
    LANGUAGE sql STABLE
    SET search_path = nexura, pg_catalog
AS $$
    SELECT websearch_to_tsquery(search_config(), query)
$$;

-- Searchable text of a document: text nodes, button texts and captions, never attributes such
-- as URLs or media IDs.
CREATE FUNCTION content_body_texts(body jsonb) RETURNS jsonb
    LANGUAGE sql IMMUTABLE
    SET search_path = nexura, pg_catalog
AS $$
    SELECT coalesce(jsonb_path_query_array(body, 'strict $.**.text'), '[]'::jsonb)
        || coalesce(jsonb_path_query_array(body, 'strict $.**.caption'), '[]'::jsonb)
$$;

-- Weights: title A, excerpt B, text C. The parser drops the tags of legacy HTML.
CREATE FUNCTION content_search_vector(cfg regconfig, title text, excerpt text, body jsonb, legacy text)
    RETURNS tsvector
    LANGUAGE sql IMMUTABLE
    SET search_path = nexura, pg_catalog
AS $$
    SELECT setweight(to_tsvector(cfg, coalesce(title, '')), 'A')
        || setweight(to_tsvector(cfg, coalesce(excerpt, '')), 'B')
        || setweight(jsonb_to_tsvector(cfg, content_body_texts(body), '["string"]'), 'C')
        || setweight(to_tsvector(cfg, coalesce(legacy, '')), 'C')
$$;

-- Plain text for the snippets of search hits. Legacy HTML keeps its entities; the application
-- decodes them.
CREATE FUNCTION content_search_text(excerpt text, body jsonb, legacy text) RETURNS text
    LANGUAGE sql IMMUTABLE
    SET search_path = nexura, pg_catalog
AS $$
    SELECT concat_ws(' ',
        excerpt,
        (SELECT string_agg(t, ' ') FROM jsonb_array_elements_text(content_body_texts(body)) AS t),
        regexp_replace(legacy, '<[^>]*>', ' ', 'g'))
$$;

CREATE FUNCTION content_search_update() RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = nexura, pg_catalog
AS $$
BEGIN
    INSERT INTO content_search (content_id, vector)
    VALUES (NEW.id, content_search_vector(search_config(), NEW.title, NEW.excerpt, NEW.body, NEW.body_legacy_html))
    ON CONFLICT (content_id) DO UPDATE SET vector = EXCLUDED.vector;
    RETURN NULL;
END
$$;

CREATE TRIGGER content_search_insert
    AFTER INSERT ON content
    FOR EACH ROW EXECUTE FUNCTION content_search_update();

-- Hibernate writes every column on update; only a changed text rebuilds the vector.
CREATE TRIGGER content_search_update
    AFTER UPDATE ON content
    FOR EACH ROW
    WHEN (OLD.title IS DISTINCT FROM NEW.title
        OR OLD.excerpt IS DISTINCT FROM NEW.excerpt
        OR OLD.body IS DISTINCT FROM NEW.body
        OR OLD.body_legacy_html IS DISTINCT FROM NEW.body_legacy_html)
    EXECUTE FUNCTION content_search_update();

INSERT INTO content_search (content_id, vector)
SELECT id, content_search_vector(search_config(), title, excerpt, body, body_legacy_html) FROM content;

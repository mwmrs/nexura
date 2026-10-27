-- Seed data for development and tests (SPEC §19, M1). Loaded only in the %dev and %test
-- profiles (db/seed is not a migration location in production). Runs once on an empty database;
-- to apply changes, reset the dev database.
--
-- All users have the publicly known password "nexura-dev-passwort" (deploy/dev-secrets/README.md).
-- Staff accounts have no TOTP yet, so the first login leads to the 2FA setup (SPEC §13.2).

CREATE FUNCTION pg_temp.doc(VARIADIC paragraphs text[]) RETURNS jsonb LANGUAGE sql AS $$
    SELECT jsonb_build_object('type', 'doc', 'content', coalesce(jsonb_agg(
        jsonb_build_object('type', 'paragraph', 'content',
            jsonb_build_array(jsonb_build_object('type', 'text', 'text', p)))), '[]'::jsonb))
    FROM unnest(paragraphs) AS p
$$;

DO $seed$
DECLARE
    u_admin bigint; u_editor bigint; u_author bigint; u_contributor bigint; u_member bigint; u_team bigint;
    g_team bigint; g_board bigint;
    t_general bigint; t_news bigint; t_club bigint; t_howto bigint; t_dates bigint;
    p_about bigint; p_members bigint; p_board bigint; p_imprint bigint; p_privacy bigint; p_landing bigint;
    c_id bigint; m_primary bigint; m_footer bigint; mi_about bigint;
    pw constant text := '$argon2id$v=19$m=19456,t=2,p=1$jyPQaGZZLMPe+hOraDk/hA$VPUsRtB+hwnTrEpzuaclkrSNpucsR2ZjKoTV/JyzLIk';
BEGIN
    IF EXISTS (SELECT 1 FROM app_user) THEN
        RAISE NOTICE 'Seed skipped: database is not empty';
        RETURN;
    END IF;

    INSERT INTO app_user (username, email, display_name, slug, role, password_hash, password_scheme) VALUES
        ('admin', 'admin@example.test', 'Ada Admin', 'ada-admin', 'admin', pw, 'argon2id') RETURNING id INTO u_admin;
    INSERT INTO app_user (username, email, display_name, slug, role, password_hash, password_scheme) VALUES
        ('redaktion', 'redaktion@example.test', 'Erik Redakteur', 'erik-redakteur', 'editor', pw, 'argon2id') RETURNING id INTO u_editor;
    INSERT INTO app_user (username, email, display_name, slug, role, password_hash, password_scheme) VALUES
        ('autorin', 'autorin@example.test', 'Anna Autorin', 'anna-autorin', 'author', pw, 'argon2id') RETURNING id INTO u_author;
    INSERT INTO app_user (username, email, display_name, slug, role, password_hash, password_scheme) VALUES
        ('beitrag', 'beitrag@example.test', 'Ben Beitragender', 'ben-beitragender', 'contributor', pw, 'argon2id') RETURNING id INTO u_contributor;
    INSERT INTO app_user (username, email, display_name, slug, role, password_hash, password_scheme) VALUES
        ('mitglied', 'mitglied@example.test', 'Mia Mitglied', 'mia-mitglied', 'member', pw, 'argon2id') RETURNING id INTO u_member;
    INSERT INTO app_user (username, email, display_name, slug, role, password_hash, password_scheme) VALUES
        ('team', 'team@example.test', 'Tom Team', 'tom-team', 'member', pw, 'argon2id') RETURNING id INTO u_team;

    INSERT INTO user_group (name, description) VALUES ('Team', 'Aktive im Verein') RETURNING id INTO g_team;
    INSERT INTO user_group (name, description) VALUES ('Vorstand', 'Vorstand des Vereins') RETURNING id INTO g_board;
    INSERT INTO user_group_member (group_id, user_id) VALUES (g_team, u_team), (g_team, u_author), (g_board, u_editor);

    INSERT INTO term (taxonomy, name, slug, description) VALUES
        ('category', 'Allgemeines', 'allgemeines', 'Alles rund um die Website') RETURNING id INTO t_general;
    INSERT INTO term (taxonomy, name, slug, description) VALUES
        ('category', 'Neuigkeiten', 'neuigkeiten', 'Aktuelles aus dem Verein') RETURNING id INTO t_news;
    INSERT INTO term (taxonomy, name, slug) VALUES ('category', 'Vereinsleben', 'vereinsleben') RETURNING id INTO t_club;
    INSERT INTO term (taxonomy, name, slug) VALUES ('tag', 'Anleitung', 'anleitung') RETURNING id INTO t_howto;
    INSERT INTO term (taxonomy, name, slug) VALUES ('tag', 'Termine', 'termine') RETURNING id INTO t_dates;

    -- Posts ------------------------------------------------------------------------------
    INSERT INTO content (type, status, visibility, title, slug, excerpt, body, author_id, published_at) VALUES
        ('post', 'published', 'public', 'Willkommen bei Nexura', 'willkommen-bei-nexura',
         'Nexura ist ein schlankes CMS, bei dem Sicherheit an erster Stelle steht.',
         pg_temp.doc('Nexura ist ein schlankes CMS für Artikel, Blogs und Seiten.',
                     'Dieser Beitrag ist öffentlich und für alle sichtbar.'),
         u_author, now() - interval '1 day') RETURNING id INTO c_id;
    INSERT INTO content_term VALUES (c_id, t_general), (c_id, t_howto);

    INSERT INTO content (type, status, visibility, title, slug, excerpt, body, author_id, published_at) VALUES
        ('post', 'published', 'public', 'Alle Blocktypen', 'alle-blocktypen',
         'Ein Beitrag mit jedem Blocktyp der ersten Version.',
         '{"type":"doc","content":[{"type":"heading","attrs":{"level":2},"content":[{"type":"text","text":"Überschrift <2>"}]},{"type":"paragraph","attrs":{"textAlign":null},"content":[{"type":"text","text":"Fett","marks":[{"type":"bold"}]},{"type":"text","text":" und "},{"type":"text","text":"Link","marks":[{"type":"link","attrs":{"href":"https://example.org","target":"_blank","rel":null,"class":null}}]},{"type":"hardBreak"},{"type":"text","text":"kursiv","marks":[{"type":"italic"},{"type":"underline"},{"type":"strike"},{"type":"highlight"}]},{"type":"text","text":"2","marks":[{"type":"superscript"}]},{"type":"text","text":"x","marks":[{"type":"subscript"}]},{"type":"text","text":"code()","marks":[{"type":"code"}]}]},{"type":"paragraph"},{"type":"bulletList","content":[{"type":"listItem","content":[{"type":"paragraph","content":[{"type":"text","text":"Eins"}]}]},{"type":"listItem","content":[{"type":"paragraph","content":[{"type":"text","text":"Zwei"}]},{"type":"orderedList","attrs":{"start":3},"content":[{"type":"listItem","content":[{"type":"paragraph","content":[{"type":"text","text":"Drei"}]}]}]}]}]},{"type":"blockquote","content":[{"type":"paragraph","content":[{"type":"text","text":"Zitat"}]}]},{"type":"codeBlock","attrs":{"language":"java"},"content":[{"type":"text","text":"if (a < b) { return \"x\"; }"}]},{"type":"horizontalRule"},{"type":"image","attrs":{"mediaId":"0f8fad5b-d9cb-469f-a165-70867728950e","alt":"Ein Bild","caption":"Bildunterschrift","align":"wide"}},{"type":"gallery","attrs":{"mediaIds":["0f8fad5b-d9cb-469f-a165-70867728950e","7c9e6679-7425-40de-944b-e07fc1f90ae7"],"columns":2,"align":"full"}},{"type":"embed","attrs":{"url":"https://www.youtube.com/watch?v=dQw4w9WgXcQ","caption":"Ein Video","align":"wide"}},{"type":"table","attrs":{"align":"wide"},"content":[{"type":"tableRow","content":[{"type":"tableHeader","attrs":{"colspan":1,"rowspan":1,"colwidth":null},"content":[{"type":"paragraph","content":[{"type":"text","text":"Kopf"}]}]},{"type":"tableHeader","content":[{"type":"paragraph","content":[{"type":"text","text":"Kopf 2"}]}]}]},{"type":"tableRow","content":[{"type":"tableCell","attrs":{"colspan":2,"rowspan":1,"colwidth":[120,80]},"content":[{"type":"paragraph","content":[{"type":"text","text":"Zelle"}]}]}]}]},{"type":"columns","attrs":{"align":"wide"},"content":[{"type":"column","content":[{"type":"paragraph","content":[{"type":"text","text":"Links"}]}]},{"type":"column","content":[{"type":"paragraph","content":[{"type":"text","text":"Rechts"}]}]}]},{"type":"callout","attrs":{"variant":"warning"},"content":[{"type":"paragraph","content":[{"type":"text","text":"Achtung"}]}]},{"type":"button","attrs":{"text":"Mehr erfahren","url":"https://example.org/mehr","variant":"secondary"}},{"type":"html","attrs":{"html":"<p onclick=\"alert(1)\">Roh <script>alert(1)</script><em>HTML</em></p>"}}]}'::jsonb, u_admin, now() - interval '2 days') RETURNING id INTO c_id;
    INSERT INTO content_term VALUES (c_id, t_general), (c_id, t_howto);

    INSERT INTO content (type, status, visibility, title, slug, excerpt, body, author_id, layout, published_at) VALUES
        ('post', 'published', 'public', 'Sommerfest mit großem Titelbild', 'sommerfest',
         'Unser Sommerfest war ein voller Erfolg – ein Rückblick.',
         pg_temp.doc('Bei bestem Wetter haben wir gemeinsam gefeiert.',
                     'Dieser Beitrag nutzt die Layout-Variante „Großes Titelbild“.'),
         u_author, 'wide-hero', now() - interval '3 days') RETURNING id INTO c_id;
    INSERT INTO content_term VALUES (c_id, t_club), (c_id, t_dates);

    INSERT INTO content (type, status, visibility, title, slug, excerpt, body, author_id, layout, published_at) VALUES
        ('post', 'published', 'public', 'Lesen ohne Seitenleiste', 'ohne-seitenleiste',
         'Ein längerer Text in der Variante „Ohne Seitenleiste“.',
         pg_temp.doc('Manche Texte brauchen Ruhe. Diese Variante blendet die Seitenleiste aus.'),
         u_editor, 'no-sidebar', now() - interval '4 days') RETURNING id INTO c_id;
    INSERT INTO content_term VALUES (c_id, t_general);

    INSERT INTO content (type, status, visibility, title, slug, excerpt, body, author_id, published_at) VALUES
        ('post', 'published', 'members', 'Neuigkeiten für Mitglieder', 'neuigkeiten-fuer-mitglieder',
         'Nur angemeldete Mitglieder können diesen Beitrag lesen.',
         pg_temp.doc('Dieser Beitrag hat die Sichtbarkeit „Mitglieder“.'),
         u_editor, now() - interval '5 days') RETURNING id INTO c_id;
    INSERT INTO content_term VALUES (c_id, t_news);

    INSERT INTO content (type, status, visibility, title, slug, excerpt, body, author_id, published_at) VALUES
        ('post', 'published', 'restricted', 'Interne Planung des Teams', 'interne-planung',
         'Nur für die Gruppe Team freigegeben.',
         pg_temp.doc('Dieser Beitrag ist eingeschränkt und nur für die Gruppe „Team“ lesbar.'),
         u_admin, now() - interval '6 days') RETURNING id INTO c_id;
    INSERT INTO content_term VALUES (c_id, t_news);
    INSERT INTO content_acl (content_id, principal_type, principal_id, permission) VALUES (c_id, 'group', g_team, 'read');

    INSERT INTO content (type, status, visibility, title, slug, body, author_id) VALUES
        ('post', 'draft', 'public', 'Ein Entwurf', 'ein-entwurf', pg_temp.doc('Noch nicht fertig.'), u_contributor);
    INSERT INTO content (type, status, visibility, title, slug, body, author_id, published_at) VALUES
        ('post', 'scheduled', 'public', 'Geplanter Beitrag', 'geplanter-beitrag',
         pg_temp.doc('Erscheint erst in der Zukunft.'), u_author, now() + interval '7 days');

    FOR i IN 1..8 LOOP
        INSERT INTO content (type, status, visibility, title, slug, body, author_id, published_at) VALUES
            ('post', 'published', 'public', 'Vereinsnachricht ' || i, 'vereinsnachricht-' || i,
             pg_temp.doc('Eine kurze Nachricht aus dem Vereinsleben (Nummer ' || i || ').'),
             CASE WHEN i % 2 = 0 THEN u_author ELSE u_editor END, now() - (i + 7) * interval '1 day')
            RETURNING id INTO c_id;
        INSERT INTO content_term VALUES (c_id, t_club);
    END LOOP;

    -- Pages ------------------------------------------------------------------------------
    INSERT INTO content (type, status, visibility, title, slug, body, author_id, menu_order, published_at) VALUES
        ('page', 'published', 'public', 'Über uns', 'ueber-uns',
         pg_temp.doc('Wir sind ein kleiner Verein mit großen Zielen.'), u_editor, 1, now() - interval '30 days')
        RETURNING id INTO p_about;
    INSERT INTO content (type, status, visibility, title, slug, body, author_id, parent_id, acl_inherit, published_at) VALUES
        ('page', 'published', 'public', 'Team', 'team',
         pg_temp.doc('Diese Unterseite erbt die Sichtbarkeit von „Über uns“.'), u_editor, p_about, true, now() - interval '30 days');

    INSERT INTO content (type, status, visibility, title, slug, body, author_id, menu_order, published_at) VALUES
        ('page', 'published', 'members', 'Mitgliederbereich', 'mitglieder',
         pg_temp.doc('Willkommen im Mitgliederbereich.'), u_editor, 2, now() - interval '30 days')
        RETURNING id INTO p_members;
    INSERT INTO content (type, status, visibility, title, slug, body, author_id, parent_id, acl_inherit, published_at) VALUES
        ('page', 'published', 'public', 'Protokolle', 'protokolle',
         pg_temp.doc('Erbt „Mitglieder“ von der Elternseite, obwohl hier „öffentlich“ eingetragen ist.'),
         u_editor, p_members, true, now() - interval '30 days');

    INSERT INTO content (type, status, visibility, title, slug, body, author_id, published_at) VALUES
        ('page', 'published', 'restricted', 'Vorstand', 'vorstand',
         pg_temp.doc('Nur für den Vorstand.'), u_admin, now() - interval '30 days') RETURNING id INTO p_board;
    INSERT INTO content_acl (content_id, principal_type, principal_id, permission)
        VALUES (p_board, 'group', g_board, 'write');

    INSERT INTO content (type, status, visibility, title, slug, body, author_id, layout, published_at) VALUES
        ('page', 'published', 'public', 'Unser Angebot', 'angebot',
         '{"type":"doc","content":[
            {"type":"heading","attrs":{"level":2},"content":[{"type":"text","text":"Unser Angebot"}]},
            {"type":"paragraph","content":[{"type":"text","text":"Diese Seite nutzt die Layout-Variante „Landingpage“."}]},
            {"type":"columns","attrs":{"align":"wide"},"content":[
              {"type":"column","content":[{"type":"heading","attrs":{"level":3},"content":[{"type":"text","text":"Kurse"}]},{"type":"paragraph","content":[{"type":"text","text":"Für alle Altersgruppen."}]}]},
              {"type":"column","content":[{"type":"heading","attrs":{"level":3},"content":[{"type":"text","text":"Treffen"}]},{"type":"paragraph","content":[{"type":"text","text":"Jeden ersten Freitag im Monat."}]}]},
              {"type":"column","content":[{"type":"heading","attrs":{"level":3},"content":[{"type":"text","text":"Ausflüge"}]},{"type":"paragraph","content":[{"type":"text","text":"Zweimal im Jahr."}]}]}]},
            {"type":"button","attrs":{"text":"Kontakt aufnehmen","url":"/ueber-uns","variant":"primary"}}]}'::jsonb,
         u_editor, 'landing', now() - interval '30 days') RETURNING id INTO p_landing;

    INSERT INTO content (type, status, visibility, title, slug, body, author_id, published_at) VALUES
        ('page', 'published', 'public', 'Impressum', 'impressum',
         pg_temp.doc('Angaben gemäß § 5 DDG (Beispiel).'), u_admin, now() - interval '30 days') RETURNING id INTO p_imprint;
    INSERT INTO content (type, status, visibility, title, slug, body, author_id, published_at) VALUES
        ('page', 'published', 'public', 'Datenschutz', 'datenschutz',
         pg_temp.doc('Diese Website verwendet keine Cookies für Besucher.'), u_admin, now() - interval '30 days')
        RETURNING id INTO p_privacy;

    -- Menus --------------------------------------------------------------------------------
    INSERT INTO menu (name, location) VALUES ('Hauptmenü', 'primary') RETURNING id INTO m_primary;
    INSERT INTO menu (name, location) VALUES ('Fußzeile', 'footer') RETURNING id INTO m_footer;
    INSERT INTO menu_item (menu_id, position, label, target_type, url) VALUES (m_primary, 1, 'Start', 'url', '/');
    INSERT INTO menu_item (menu_id, position, label, target_type, target_id) VALUES
        (m_primary, 2, 'Über uns', 'content', p_about) RETURNING id INTO mi_about;
    INSERT INTO menu_item (menu_id, parent_id, position, label, target_type, target_id) VALUES
        (m_primary, mi_about, 1, 'Unser Angebot', 'content', p_landing);
    INSERT INTO menu_item (menu_id, position, label, target_type, target_id) VALUES
        (m_primary, 3, 'Neuigkeiten', 'term', t_news),
        (m_primary, 4, 'Mitglieder', 'content', p_members),
        (m_primary, 5, 'Vorstand', 'content', p_board),
        (m_footer, 1, 'Impressum', 'content', p_imprint),
        (m_footer, 2, 'Datenschutz', 'content', p_privacy);

    -- Settings and redirects ----------------------------------------------------------------
    INSERT INTO setting (key, value) VALUES
        ('site.title', '"Nexura"'),
        ('site.tagline', '"Ein sicheres, schlankes CMS"'),
        ('site.timezone', '"Europe/Berlin"'),
        ('site.locale', '"de-DE"'),
        ('reading.front_page_public', '"widgets"'),
        ('reading.front_page_members', '"widgets"'),
        ('reading.posts_per_page', '5'),
        ('permalink.post_pattern', '"/{yyyy}/{mm}/{slug}"'),
        ('theme.active', '"default"')
    ON CONFLICT (key) DO NOTHING;

    INSERT INTO redirect (source_path, target_path, status_code) VALUES
        ('/alter-pfad', '/ueber-uns', 301),
        ('/geloescht', NULL, 410);
END
$seed$;

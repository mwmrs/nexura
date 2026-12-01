-- Invented WordPress data for the importer tests (SPEC §16). Only the tables and columns the
-- importer reads, in WordPress' own definitions (wp-admin/includes/schema.php), shortened.
-- Every name, address and password is made up. Passwords of the hashes:
--   $P$BtVqxq… / $wp$2y$05$So48… / $2y$05$bfGf…  "korrekt Pferd Batterie"
--   5f4dcc3b…                                    "password" (unsalted MD5, very old WordPress)
-- Runs as root in the container's init directory, so it also creates the read-only user.

SET NAMES utf8mb4;

CREATE TABLE wp_users (
    ID bigint(20) unsigned NOT NULL AUTO_INCREMENT,
    user_login varchar(60) NOT NULL DEFAULT '',
    user_pass varchar(255) NOT NULL DEFAULT '',
    user_nicename varchar(50) NOT NULL DEFAULT '',
    user_email varchar(100) NOT NULL DEFAULT '',
    user_url varchar(100) NOT NULL DEFAULT '',
    user_registered datetime NOT NULL DEFAULT '0000-00-00 00:00:00',
    user_activation_key varchar(255) NOT NULL DEFAULT '',
    user_status int(11) NOT NULL DEFAULT 0,
    display_name varchar(250) NOT NULL DEFAULT '',
    PRIMARY KEY (ID)
) DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_520_ci;

CREATE TABLE wp_usermeta (
    umeta_id bigint(20) unsigned NOT NULL AUTO_INCREMENT,
    user_id bigint(20) unsigned NOT NULL DEFAULT 0,
    meta_key varchar(255) DEFAULT NULL,
    meta_value longtext,
    PRIMARY KEY (umeta_id)
) DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_520_ci;

CREATE TABLE wp_terms (
    term_id bigint(20) unsigned NOT NULL AUTO_INCREMENT,
    name varchar(200) NOT NULL DEFAULT '',
    slug varchar(200) NOT NULL DEFAULT '',
    term_group bigint(10) NOT NULL DEFAULT 0,
    PRIMARY KEY (term_id)
) DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_520_ci;

CREATE TABLE wp_term_taxonomy (
    term_taxonomy_id bigint(20) unsigned NOT NULL AUTO_INCREMENT,
    term_id bigint(20) unsigned NOT NULL DEFAULT 0,
    taxonomy varchar(32) NOT NULL DEFAULT '',
    description longtext NOT NULL,
    parent bigint(20) unsigned NOT NULL DEFAULT 0,
    count bigint(20) NOT NULL DEFAULT 0,
    PRIMARY KEY (term_taxonomy_id)
) DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_520_ci;

CREATE TABLE wp_options (
    option_id bigint(20) unsigned NOT NULL AUTO_INCREMENT,
    option_name varchar(191) NOT NULL DEFAULT '',
    option_value longtext NOT NULL,
    autoload varchar(20) NOT NULL DEFAULT 'yes',
    PRIMARY KEY (option_id)
) DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_520_ci;

INSERT INTO wp_users (ID, user_login, user_pass, user_nicename, user_email, user_registered, display_name) VALUES
    -- new admin, phpass
    (1, 'mila', '$P$BtVqxqaALUJgGjLY0lRhu9yuucOdWV/', 'mila', 'mila@famz.test', '2015-03-01 10:00:00', 'Mila Mertens'),
    -- new editor, WordPress 6.8+ bcrypt, percent-encoded nicename
    (2, 'joerg', '$wp$2y$05$So48OA9x6XfcaJ35x5B6m.oBwZREYaqIw0wtaC/oUDIsvagW.SmMu', 'j%c3%b6rg-schmidt', 'joerg@famz.test', '2016-05-02 11:30:00', 'Jörg Schmidt'),
    -- same username as the seed admin: linked
    (3, 'Admin', '$P$BtVqxqaALUJgGjLY0lRhu9yuucOdWV/', 'admin', 'webmaster@famz.test', '2014-01-01 00:00:00', 'Webmaster'),
    -- same e-mail as the seed editor: linked
    (4, 'ben', '$P$BtVqxqaALUJgGjLY0lRhu9yuucOdWV/', 'ben', 'Redaktion@example.test', '2017-01-01 00:00:00', 'Ben'),
    -- username of the seed author, e-mail of the seed member: skipped
    (5, 'autorin', '$P$BtVqxqaALUJgGjLY0lRhu9yuucOdWV/', 'autorin', 'mitglied@example.test', '2017-01-01 00:00:00', 'Doppelt'),
    -- subscriber with an old unsalted MD5 hash
    (6, 'leser', '5f4dcc3b5aa765d61d8327deb882cf99', 'leser', 'leser@famz.test', '0000-00-00 00:00:00', 'Lea Leser'),
    -- no capabilities at all, unknown hash format
    (7, 'gast', 'kein-hash', 'gast', 'gast@famz.test', '2018-01-01 00:00:00', ''),
    -- editor and author (highest wins) plus a plugin role, plain bcrypt
    (8, 'multi', '$2y$05$bfGfu4DrL8LAep8J09VK9.KtY6ywyFqhTCOP0oK/APkO8mLeBIfiO', 'multi', 'multi@famz.test', '2019-01-01 00:00:00', 'Max Multi'),
    -- only a plugin role
    (9, 'shop', '$P$BtVqxqaALUJgGjLY0lRhu9yuucOdWV/', 'shop', 'shop@famz.test', '2019-01-01 00:00:00', 'Shop'),
    -- e-mail address as login
    (10, 'anna@famz.test', '$P$BtVqxqaALUJgGjLY0lRhu9yuucOdWV/', 'anna-famz-test', 'anna@famz.test', '2020-01-01 00:00:00', 'Anna A.'),
    -- broken capabilities (an object): treated as no role
    (11, 'objekt', '$P$BtVqxqaALUJgGjLY0lRhu9yuucOdWV/', 'objekt', 'objekt@famz.test', '2020-01-01 00:00:00', 'Olga Objekt');

INSERT INTO wp_usermeta (user_id, meta_key, meta_value) VALUES
    (1, 'wp_capabilities', 'a:1:{s:13:"administrator";b:1;}'),
    (2, 'wp_capabilities', 'a:1:{s:6:"editor";b:1;}'),
    (3, 'wp_capabilities', 'a:1:{s:13:"administrator";b:1;}'),
    (4, 'wp_capabilities', 'a:1:{s:6:"author";b:1;}'),
    (5, 'wp_capabilities', 'a:1:{s:6:"author";b:1;}'),
    (6, 'wp_capabilities', 'a:1:{s:10:"subscriber";b:1;}'),
    (8, 'wp_capabilities', 'a:3:{s:6:"author";b:1;s:6:"editor";b:1;s:12:"shop_manager";b:1;}'),
    (9, 'wp_capabilities', 'a:1:{s:12:"shop_manager";b:1;}'),
    (10, 'wp_capabilities', 'a:1:{s:6:"author";b:1;}'),
    (11, 'wp_capabilities', 'O:8:"stdClass":1:{s:5:"admin";b:1;}'),
    (1, 'wp_user_level', '10'),
    (6, 'other_capabilities', 'a:1:{s:13:"administrator";b:1;}');

INSERT INTO wp_terms (term_id, name, slug) VALUES
    (1, 'Allgemein', 'allgemein'),
    (2, 'Vereinsleben', 'vereinsleben'),
    (3, 'Größere Projekte', 'gr%c3%b6%c3%9fere-projekte'),
    (4, 'Unterprojekt', 'unterprojekt'),
    (5, 'Tief unten', 'tief-unten'),
    (6, 'Kunst &amp; Kultur', 'kunst-kultur'),
    (7, 'Hauptmenü', 'hauptmenue'),
    (8, 'Kreis A', 'kreis-a'),
    (9, 'Kreis B', 'kreis-b'),
    (10, 'Café', 'caf%c3%a9');

-- Children come before their parents on purpose.
INSERT INTO wp_term_taxonomy (term_taxonomy_id, term_id, taxonomy, description, parent) VALUES
    (1, 1, 'category', '', 0),
    (2, 5, 'category', '', 4),
    (3, 4, 'category', '<p>Ein <strong>Unterprojekt</strong> &amp; mehr</p>', 3),
    (4, 3, 'category', 'Alles, was größer ist', 0),
    (5, 2, 'category', 'Aus WordPress', 0),
    (6, 6, 'post_tag', '', 0),
    (7, 7, 'nav_menu', '', 0),
    (8, 8, 'category', '', 9),
    (9, 9, 'category', '', 8),
    (10, 10, 'post_tag', '', 0);

INSERT INTO wp_options (option_name, option_value) VALUES
    ('siteurl', 'https://famz.test'),
    ('home', 'https://www.famz.test'),
    ('blogname', 'FamZ &amp; Freunde'),
    ('blogdescription', 'Das Familienzentrum'),
    ('timezone_string', ''),
    ('gmt_offset', '1'),
    ('posts_per_page', '12'),
    ('show_on_front', 'page'),
    ('page_on_front', '200'),
    ('permalink_structure', '/%year%/%monthnum%/%day%/%postname%/'),
    ('date_format', 'j. F Y');


CREATE TABLE wp_posts (
    ID bigint(20) unsigned NOT NULL AUTO_INCREMENT,
    post_author bigint(20) unsigned NOT NULL DEFAULT 0,
    post_date datetime NOT NULL DEFAULT '0000-00-00 00:00:00',
    post_date_gmt datetime NOT NULL DEFAULT '0000-00-00 00:00:00',
    post_content longtext NOT NULL,
    post_title text NOT NULL,
    post_excerpt text NOT NULL,
    post_status varchar(20) NOT NULL DEFAULT 'publish',
    comment_status varchar(20) NOT NULL DEFAULT 'open',
    post_password varchar(255) NOT NULL DEFAULT '',
    post_name varchar(200) NOT NULL DEFAULT '',
    post_parent bigint(20) unsigned NOT NULL DEFAULT 0,
    menu_order int(11) NOT NULL DEFAULT 0,
    post_type varchar(20) NOT NULL DEFAULT 'post',
    post_mime_type varchar(100) NOT NULL DEFAULT '',
    PRIMARY KEY (ID)
) DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_520_ci;

CREATE TABLE wp_postmeta (
    meta_id bigint(20) unsigned NOT NULL AUTO_INCREMENT,
    post_id bigint(20) unsigned NOT NULL DEFAULT 0,
    meta_key varchar(255) DEFAULT NULL,
    meta_value longtext,
    PRIMARY KEY (meta_id)
) DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_520_ci;

CREATE TABLE wp_term_relationships (
    object_id bigint(20) unsigned NOT NULL DEFAULT 0,
    term_taxonomy_id bigint(20) unsigned NOT NULL DEFAULT 0,
    term_order int(11) NOT NULL DEFAULT 0,
    PRIMARY KEY (object_id, term_taxonomy_id)
) DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_520_ci;

-- Attachments: images, a PDF, a copy of an image (same bytes), files that are not imported.
INSERT INTO wp_posts (ID, post_author, post_date, post_date_gmt, post_content, post_title, post_excerpt, post_status, post_name, post_parent, post_type, post_mime_type) VALUES
    (10, 1, '2024-05-01 12:00:00', '2024-05-01 10:00:00', '', 'Foto', 'Ein &lt;b&gt;Foto&lt;/b&gt;', 'inherit', 'foto', 100, 'attachment', 'image/jpeg'),
    (11, 2, '2024-05-01 12:00:00', '2024-05-01 10:00:00', '', 'Bild', '', 'inherit', 'bild', 100, 'attachment', 'image/png'),
    (12, 1, '2024-05-01 12:00:00', '2024-05-01 10:00:00', '', 'Flyer', '', 'inherit', 'flyer', 100, 'attachment', 'application/pdf'),
    (13, 1, '2024-05-01 12:00:00', '2024-05-01 10:00:00', '', 'Folge', '', 'inherit', 'folge', 100, 'attachment', 'audio/mpeg'),
    (14, 1, '2024-05-01 12:00:00', '2024-05-01 10:00:00', '', 'Logo', '', 'inherit', 'logo', 0, 'attachment', 'image/svg+xml'),
    (15, 1, '2024-05-01 12:00:00', '2024-05-01 10:00:00', '', 'Kopie', '', 'inherit', 'kopie', 0, 'attachment', 'image/jpeg'),
    (16, 1, '2024-05-01 12:00:00', '2024-05-01 10:00:00', '', 'Geheim', '', 'inherit', 'geheim', 101, 'attachment', 'image/webp'),
    (17, 1, '2024-05-01 12:00:00', '2024-05-01 10:00:00', '', 'Kaputt', '', 'inherit', 'kaputt', 0, 'attachment', 'image/jpeg'),
    (18, 1, '2024-05-01 12:00:00', '2024-05-01 10:00:00', '', 'Ausbruch', '', 'inherit', 'ausbruch', 0, 'attachment', 'text/plain'),
    (19, 1, '2024-05-01 12:00:00', '2024-05-01 10:00:00', '', 'Fehlt', '', 'inherit', 'fehlt', 0, 'attachment', 'image/jpeg'),
    (20, 1, '2024-05-01 12:00:00', '2024-05-01 10:00:00', '', 'Film', '', 'inherit', 'film', 100, 'attachment', 'video/quicktime'),
    (21, 1, '2024-05-01 12:00:00', '2024-05-01 10:00:00', '', 'Roh', '', 'inherit', 'roh', 100, 'attachment', 'video/quicktime');

INSERT INTO wp_postmeta (post_id, meta_key, meta_value) VALUES
    (10, '_wp_attached_file', '2024/05/foto.jpg'),
    (10, '_wp_attachment_image_alt', 'Kinder beim Basteln'),
    (10, '_wp_attachment_metadata', 'a:3:{s:5:"width";i:60;s:6:"height";i:40;s:4:"file";s:16:"2024/05/foto.jpg";}'),
    (11, '_wp_attached_file', '2024/05/bild.png'),
    (12, '_wp_attached_file', '2024/05/flyer.pdf'),
    (13, '_wp_attached_file', '2024/05/folge.mp3'),
    (14, '_wp_attached_file', '2024/05/logo.svg'),
    (15, '_wp_attached_file', '2024/05/foto-kopie.jpg'),
    (16, '_wp_attached_file', '2024/05/geheim.webp'),
    (17, '_wp_attached_file', '2024/05/kaputt.jpg'),
    (18, '_wp_attached_file', '../geheim.txt'),
    (19, '_wp_attached_file', '2024/05/gibt-es-nicht.jpg'),
    (20, '_wp_attached_file', '2024/05/film.mov'),
    (21, '_wp_attached_file', '2024/05/roh.mov'),
    (100, '_thumbnail_id', '10'),
    (100, '_oembed_0c8b1e9b0f7f2a6c1b4c6d0e5a2f3b4c', '<iframe title="Erfundenes Diagramm" aria-label="Säulen" id="datawrapper-chart-AbC12" src="https://datawrapper.dwcdn.net/AbC12/3/" scrolling="no" frameborder="0" style="width: 0; min-width: 100% !important; border: none;" height="476" data-external="1"></iframe><script type="text/javascript">!function(){}();</script>'),
    (100, '_oembed_time_0c8b1e9b0f7f2a6c1b4c6d0e5a2f3b4c', '1714600000'),
    (100, '_oembed_ffffffffffffffffffffffffffffffff', '{{unknown}}'),
    (101, '_thumbnail_id', '16');

-- Posts and pages. 106-108 must not be imported (revision, auto-draft, trash).
INSERT INTO wp_posts (ID, post_author, post_date, post_date_gmt, post_content, post_title, post_excerpt, post_status, comment_status, post_password, post_name, post_parent, menu_order, post_type) VALUES
    (100, 1, '2024-05-02 12:00:00', '2024-05-02 10:00:00', '<!-- wp:paragraph -->
<p>Ein Beitrag mit <strong>Bild</strong> und <a href="https://famz.test/verein/vorstand/">internem Link</a> sowie <a href="https://www.famz.test/?p=105">altem Link</a>.</p>
<!-- /wp:paragraph -->

<!-- wp:image {"id":10,"sizeSlug":"large","align":"wide"} -->
<figure class="wp-block-image alignwide size-large"><img src="https://famz.test/wp-content/uploads/2024/05/foto-1024x683.jpg" alt="Kinder beim Basteln" class="wp-image-10"/><figcaption class="wp-element-caption">Beim Basteln</figcaption></figure>
<!-- /wp:image -->

<!-- wp:gallery {"columns":2,"linkTo":"none"} -->
<figure class="wp-block-gallery has-nested-images columns-2"><!-- wp:image {"id":10} -->
<figure class="wp-block-image"><img src="https://famz.test/wp-content/uploads/2024/05/foto.jpg" alt="" class="wp-image-10"/></figure>
<!-- /wp:image -->

<!-- wp:image {"id":11} -->
<figure class="wp-block-image"><img src="https://famz.test/wp-content/uploads/2024/05/bild.png" alt="" class="wp-image-11"/></figure>
<!-- /wp:image --></figure>
<!-- /wp:gallery -->

<!-- wp:file {"id":12} -->
<div class="wp-block-file"><a href="https://famz.test/wp-content/uploads/2024/05/flyer.pdf">Flyer herunterladen</a></div>
<!-- /wp:file -->

<!-- wp:audio {"id":13} -->
<figure class="wp-block-audio"><audio controls src="https://famz.test/wp-content/uploads/2024/05/folge.mp3"></audio><figcaption>Folge 1</figcaption></figure>
<!-- /wp:audio -->

<!-- wp:video {"id":20} -->
<figure class="wp-block-video"><video controls src="https://famz.test/wp-content/uploads/2024/05/film.mov"></video></figure>
<!-- /wp:video -->

<!-- wp:video {"id":21} -->
<figure class="wp-block-video"><video controls src="https://famz.test/wp-content/uploads/2024/05/roh.mov"></video></figure>
<!-- /wp:video -->

<!-- wp:embed {"url":"https://famz.test/wp-content/pcloud/videos/Fest%20Umzug.mp4","type":"video"} -->
<figure class="wp-block-embed is-type-video"><div class="wp-block-embed__wrapper">
https://famz.test/wp-content/pcloud/videos/Fest%20Umzug.mp4
</div></figure>
<!-- /wp:embed -->

<!-- wp:embed {"url":"https://famz.test/wp-content/pcloud/videos/fehlt.mp4","type":"video"} -->
<figure class="wp-block-embed"><div class="wp-block-embed__wrapper">
https://famz.test/wp-content/pcloud/videos/fehlt.mp4
</div></figure>
<!-- /wp:embed -->

<!-- wp:embed {"url":"https://famz.test/wp-content/pcloud/ausbruch.mp4","type":"video"} -->
<figure class="wp-block-embed"><div class="wp-block-embed__wrapper">
https://famz.test/wp-content/pcloud/ausbruch.mp4
</div></figure>
<!-- /wp:embed -->

<!-- wp:embed {"url":"https://datawrapper.dwcdn.net/AbC12/3/","type":"rich","providerNameSlug":"datawrapper"} -->
<figure class="wp-block-embed is-provider-datawrapper"><div class="wp-block-embed__wrapper">
https://datawrapper.dwcdn.net/AbC12/3/
</div></figure>
<!-- /wp:embed -->

<!-- wp:columns -->
<div class="wp-block-columns"><!-- wp:column -->
<div class="wp-block-column"><!-- wp:paragraph -->
<p>Links</p>
<!-- /wp:paragraph --></div>
<!-- /wp:column -->

<!-- wp:column -->
<div class="wp-block-column"><!-- wp:buttons -->
<div class="wp-block-buttons"><!-- wp:button -->
<div class="wp-block-button"><a class="wp-block-button__link wp-element-button" href="https://famz.test/kontakt/">Kontakt</a></div>
<!-- /wp:button --></div>
<!-- /wp:buttons --></div>
<!-- /wp:column --></div>
<!-- /wp:columns -->

<!-- wp:latest-posts {"postsToShow":3} /-->', 'Bilder &amp; mehr', '', 'publish', 'open', '', 'bilder-mehr', 0, 0, 'post'),
    (101, 2, '2024-05-03 12:00:00', '2024-05-03 10:00:00', '<!-- wp:image {"id":16} -->
<figure class="wp-block-image"><img src="https://famz.test/wp-content/uploads/2024/05/geheim.webp" alt="" class="wp-image-16"/></figure>
<!-- /wp:image -->

<!-- wp:audio -->
<figure class="wp-block-audio"><audio controls src="https://famz.test/wp-content/pcloud/privat.m4a"></audio></figure>
<!-- /wp:audio -->', 'Nur für uns', '', 'private', 'closed', '', 'nur-fuer-uns', 0, 0, 'post'),
    (102, 1, '2024-05-04 12:00:00', '2024-05-04 10:00:00', '<!-- wp:paragraph --><p>Geheim</p><!-- /wp:paragraph -->', 'Mit Passwort', '', 'publish', 'open', 'geheim', 'mit-passwort', 0, 0, 'post'),
    (103, 1, '2099-01-01 12:00:00', '2099-01-01 11:00:00', '<!-- wp:paragraph --><p>Später</p><!-- /wp:paragraph -->', 'Geplant', '', 'future', 'open', '', 'geplant', 0, 0, 'post'),
    (104, 1, '2024-05-05 12:00:00', '0000-00-00 00:00:00', '<!-- wp:paragraph --><p>Noch nicht fertig</p><!-- /wp:paragraph -->', 'Entwurf ohne Slug', '', 'draft', 'open', '', '', 0, 0, 'post'),
    (105, 6, '2015-03-01 12:00:00', '2015-03-01 11:00:00', 'Ein alter Beitrag
aus dem klassischen Editor.

[caption id="attachment_10" align="alignnone" width="300"]<a href="https://famz.test/wp-content/uploads/2024/05/foto.jpg"><img class="size-medium wp-image-10" src="https://famz.test/wp-content/uploads/2024/05/foto-300x200.jpg" alt="Foto" /></a> Alte Bildunterschrift[/caption]

[gallery columns="2" ids="10,11"]

https://www.youtube.com/watch?v=dQw4w9WgXcQ

[contact-form-7 id="5" title="Kontakt"]', 'Klassisch', 'Ein &lt;em&gt;Auszug&lt;/em&gt;', 'publish', 'closed', '', 'klassisch', 0, 0, 'post'),
    (106, 1, '2024-05-02 12:00:00', '2024-05-02 10:00:00', 'Revision', 'Revision', '', 'inherit', 'open', '', '100-revision-v1', 100, 0, 'revision'),
    (107, 1, '2024-05-02 12:00:00', '0000-00-00 00:00:00', '', 'Automatischer Entwurf', '', 'auto-draft', 'open', '', '', 0, 0, 'post'),
    (108, 1, '2024-05-02 12:00:00', '2024-05-02 10:00:00', 'Weg', 'Papierkorb', '', 'trash', 'open', '', 'weg', 0, 0, 'post'),
    (201, 1, '2024-01-02 12:00:00', '2024-01-02 11:00:00', '<!-- wp:paragraph --><p>Der Vorstand</p><!-- /wp:paragraph -->', 'Vorstand', '', 'publish', 'closed', '', 'vorstand', 200, 2, 'page'),
    (200, 1, '2024-01-01 12:00:00', '2024-01-01 11:00:00', '<!-- wp:heading --><h2 class="wp-block-heading">Wir</h2><!-- /wp:heading -->', 'Verein', '', 'publish', 'closed', '', 'verein', 0, 1, 'page'),
    (109, 5, '2024-05-06 12:00:00', '2024-05-06 10:00:00', '<!-- wp:paragraph --><p>Vom übersprungenen Benutzer</p><!-- /wp:paragraph -->', 'Ohne Autor A', '', 'publish', 'open', '', 'ohne-autor-a', 0, 0, 'post'),
    (110, 99, '2024-05-07 12:00:00', '2024-05-07 10:00:00', '<!-- wp:paragraph --><p>Von einem gelöschten Benutzer</p><!-- /wp:paragraph -->', 'Ohne Autor B', '', 'publish', 'open', '', 'ohne-autor-b', 0, 0, 'post'),
    (202, 1, '2024-01-03 12:00:00', '2024-01-03 11:00:00', '<!-- wp:paragraph --><p>Verwaist</p><!-- /wp:paragraph -->', 'Ohne Eltern', '', 'publish', 'closed', '', 'ohne-eltern', 999, 0, 'page');

INSERT INTO wp_term_relationships (object_id, term_taxonomy_id) VALUES
    (100, 4), (100, 6), (100, 10), (105, 1), (106, 1);

-- Menus (SPEC §16.2 step 6): "Hauptmenü" has the name of a seed menu and is linked; "Service" is
-- created with a page, a child page, a category (by term_id), own and foreign links, a missing
-- target with a child, and a chain deeper than four levels.
INSERT INTO wp_terms (term_id, name, slug) VALUES (11, 'Service', 'service');
INSERT INTO wp_term_taxonomy (term_taxonomy_id, term_id, taxonomy, description, parent) VALUES (11, 11, 'nav_menu', '', 0);

INSERT INTO wp_posts (ID, post_author, post_date, post_date_gmt, post_content, post_title, post_excerpt, post_status, post_name, post_parent, menu_order, post_type) VALUES
    (300, 1, '2024-01-01 12:00:00', '2024-01-01 11:00:00', '', '', '', 'publish', '300', 0, 1, 'nav_menu_item'),
    (301, 1, '2024-01-01 12:00:00', '2024-01-01 11:00:00', '', 'Unser Vorstand', '', 'publish', '301', 0, 2, 'nav_menu_item'),
    (302, 1, '2024-01-01 12:00:00', '2024-01-01 11:00:00', '', '', '', 'publish', '302', 0, 6, 'nav_menu_item'),
    (303, 1, '2024-01-01 12:00:00', '2024-01-01 11:00:00', '', 'Kontakt', '', 'publish', '303', 0, 7, 'nav_menu_item'),
    (304, 1, '2024-01-01 12:00:00', '2024-01-01 11:00:00', '', 'Partner', '', 'publish', '304', 0, 8, 'nav_menu_item'),
    (305, 1, '2024-01-01 12:00:00', '2024-01-01 11:00:00', '', 'Weg', '', 'publish', '305', 0, 9, 'nav_menu_item'),
    (306, 1, '2024-01-01 12:00:00', '2024-01-01 11:00:00', '', 'Unter Weg', '', 'publish', '306', 0, 10, 'nav_menu_item'),
    (308, 1, '2024-01-01 12:00:00', '2024-01-01 11:00:00', '', 'Ebene 3', '', 'publish', '308', 0, 3, 'nav_menu_item'),
    (309, 1, '2024-01-01 12:00:00', '2024-01-01 11:00:00', '', 'Ebene 4', '', 'publish', '309', 0, 4, 'nav_menu_item'),
    (310, 1, '2024-01-01 12:00:00', '2024-01-01 11:00:00', '', 'Ebene 5', '', 'publish', '310', 0, 5, 'nav_menu_item'),
    (311, 1, '2024-01-01 12:00:00', '2024-01-01 11:00:00', '', 'Entwurf', '', 'draft', '311', 0, 11, 'nav_menu_item'),
    (320, 1, '2024-01-01 12:00:00', '2024-01-01 11:00:00', '', 'Start', '', 'publish', '320', 0, 1, 'nav_menu_item'),
    (400, 1, '2024-01-01 12:00:00', '2024-01-01 11:00:00', '<!-- wp:navigation-link {"label":"Start","url":"/"} /-->', 'Navigation', '', 'publish', 'navigation', 0, 0, 'wp_navigation');

INSERT INTO wp_postmeta (post_id, meta_key, meta_value) VALUES
    (300, '_menu_item_type', 'post_type'), (300, '_menu_item_object', 'page'), (300, '_menu_item_object_id', '200'),
    (300, '_menu_item_menu_item_parent', '0'), (300, '_menu_item_url', ''), (300, '_menu_item_target', ''),
    (301, '_menu_item_type', 'post_type'), (301, '_menu_item_object', 'page'), (301, '_menu_item_object_id', '201'),
    (301, '_menu_item_menu_item_parent', '300'), (301, '_menu_item_url', ''), (301, '_menu_item_target', ''),
    (308, '_menu_item_type', 'custom'), (308, '_menu_item_object', 'custom'), (308, '_menu_item_object_id', '308'),
    (308, '_menu_item_menu_item_parent', '301'), (308, '_menu_item_url', '/ebene-3/'), (308, '_menu_item_target', ''),
    (309, '_menu_item_type', 'custom'), (309, '_menu_item_object', 'custom'), (309, '_menu_item_object_id', '309'),
    (309, '_menu_item_menu_item_parent', '308'), (309, '_menu_item_url', '/ebene-4/'), (309, '_menu_item_target', ''),
    (310, '_menu_item_type', 'custom'), (310, '_menu_item_object', 'custom'), (310, '_menu_item_object_id', '310'),
    (310, '_menu_item_menu_item_parent', '309'), (310, '_menu_item_url', '/ebene-5/'), (310, '_menu_item_target', ''),
    (302, '_menu_item_type', 'taxonomy'), (302, '_menu_item_object', 'category'), (302, '_menu_item_object_id', '3'),
    (302, '_menu_item_menu_item_parent', '0'), (302, '_menu_item_url', ''), (302, '_menu_item_target', ''),
    (303, '_menu_item_type', 'custom'), (303, '_menu_item_object', 'custom'), (303, '_menu_item_object_id', '303'),
    (303, '_menu_item_menu_item_parent', '0'), (303, '_menu_item_url', 'https://famz.test/kontakt/'), (303, '_menu_item_target', ''),
    (304, '_menu_item_type', 'custom'), (304, '_menu_item_object', 'custom'), (304, '_menu_item_object_id', '304'),
    (304, '_menu_item_menu_item_parent', '0'), (304, '_menu_item_url', 'https://partner.example/'), (304, '_menu_item_target', '_blank'),
    (305, '_menu_item_type', 'post_type'), (305, '_menu_item_object', 'page'), (305, '_menu_item_object_id', '999'),
    (305, '_menu_item_menu_item_parent', '0'), (305, '_menu_item_url', ''), (305, '_menu_item_target', ''),
    (306, '_menu_item_type', 'custom'), (306, '_menu_item_object', 'custom'), (306, '_menu_item_object_id', '306'),
    (306, '_menu_item_menu_item_parent', '305'), (306, '_menu_item_url', '/unter-weg/'), (306, '_menu_item_target', ''),
    (311, '_menu_item_type', 'custom'), (311, '_menu_item_object', 'custom'), (311, '_menu_item_object_id', '311'),
    (311, '_menu_item_menu_item_parent', '0'), (311, '_menu_item_url', '/entwurf/'), (311, '_menu_item_target', ''),
    (320, '_menu_item_type', 'custom'), (320, '_menu_item_object', 'custom'), (320, '_menu_item_object_id', '320'),
    (320, '_menu_item_menu_item_parent', '0'), (320, '_menu_item_url', 'https://famz.test/'), (320, '_menu_item_target', '');

INSERT INTO wp_term_relationships (object_id, term_taxonomy_id) VALUES
    (300, 11), (301, 11), (302, 11), (303, 11), (304, 11), (305, 11), (306, 11), (308, 11), (309, 11), (310, 11),
    (311, 11), (320, 7);

INSERT INTO wp_options (option_name, option_value) VALUES
    ('stylesheet', 'famz'),
    ('theme_mods_famz', 'a:2:{i:0;b:0;s:18:"nav_menu_locations";a:2:{s:7:"primary";i:7;s:6:"footer";i:11;}}'),
    ('theme_mods_alt', 'a:1:{s:18:"nav_menu_locations";a:1:{s:7:"primary";i:11;}}'),
    ('category_base', ''),
    ('tag_base', 'schlagwort');

-- Comments (SPEC §16.2 step 5). 4 is too deep for the plugin's default depth of 3 and hangs on 2.
CREATE TABLE wp_comments (
    comment_ID bigint(20) unsigned NOT NULL AUTO_INCREMENT,
    comment_post_ID bigint(20) unsigned NOT NULL DEFAULT 0,
    comment_author tinytext NOT NULL,
    comment_author_email varchar(100) NOT NULL DEFAULT '',
    comment_author_url varchar(200) NOT NULL DEFAULT '',
    comment_author_IP varchar(100) NOT NULL DEFAULT '',
    comment_date datetime NOT NULL DEFAULT '0000-00-00 00:00:00',
    comment_date_gmt datetime NOT NULL DEFAULT '0000-00-00 00:00:00',
    comment_content text NOT NULL,
    comment_approved varchar(20) NOT NULL DEFAULT '1',
    comment_type varchar(20) NOT NULL DEFAULT 'comment',
    comment_parent bigint(20) unsigned NOT NULL DEFAULT 0,
    user_id bigint(20) unsigned NOT NULL DEFAULT 0,
    PRIMARY KEY (comment_ID)
) DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_520_ci;

-- Replies come before their parents on purpose (13 answers 1).
INSERT INTO wp_comments (comment_ID, comment_post_ID, comment_author, comment_author_email, comment_author_url, comment_author_IP, comment_date, comment_date_gmt, comment_content, comment_approved, comment_type, comment_parent, user_id) VALUES
    (13, 100, 'Mila Mertens', 'mila@famz.test', '', '192.0.2.13', '2024-05-02 18:00:00', '2024-05-02 16:00:00', 'Danke!', '1', 'comment', 1, 1),
    (1, 100, 'Mila Mertens', 'mila@famz.test', '', '192.0.2.1', '2024-05-02 13:00:00', '2024-05-02 11:00:00', '<p>Toller Beitrag!</p>
<p>Mehr dazu <a href="https://famz.test/verein/">beim Verein</a> und &amp; unter <a href="https://partner.example/x">https://partner.example/x</a>.</p>', '1', 'comment', 0, 1),
    (2, 100, 'Gisela Gast', 'gisela@gast.example', 'https://gisela.example', '192.0.2.2', '2024-05-02 14:00:00', '2024-05-02 12:00:00', 'Antwort<br />in zwei Zeilen', '1', '', 1, 0),
    (3, 100, 'Gisela Gast', 'gisela@gast.example', '', '192.0.2.2', '2024-05-02 15:00:00', '2024-05-02 13:00:00', 'Tiefe 2', '1', 'comment', 2, 0),
    (4, 100, 'Gisela Gast', 'gisela@gast.example', '', '192.0.2.2', '2024-05-02 16:00:00', '2024-05-02 14:00:00', 'Zu tief', '1', 'comment', 3, 0),
    (5, 100, 'Wartend', '', '', '', '2024-05-03 12:00:00', '2024-05-03 10:00:00', 'Noch nicht freigegeben', '0', 'comment', 0, 0),
    (6, 100, 'Spammer', 'spam@spam.example', 'https://spam.example', '', '2024-05-03 12:00:00', '2024-05-03 10:00:00', 'Billig!', 'spam', 'comment', 0, 0),
    (7, 100, 'Gelöscht', '', '', '', '2024-05-03 12:00:00', '2024-05-03 10:00:00', 'Im Papierkorb', 'trash', 'comment', 0, 0),
    (8, 100, 'Anderes Blog', '', 'https://blog.example/post', '', '2024-05-03 12:00:00', '2024-05-03 10:00:00', 'Pingback', '1', 'pingback', 0, 0),
    (9, 100, 'Weg', '', '', '', '2024-05-03 12:00:00', '2024-05-03 10:00:00', 'Mit Beitrag gelöscht', 'post-trashed', 'comment', 0, 0),
    (10, 108, 'Papierkorb', '', '', '', '2024-05-03 12:00:00', '2024-05-03 10:00:00', 'Unter gelöschtem Beitrag', '1', 'comment', 0, 0),
    (11, 100, 'Leer', '', '', '', '2024-05-03 12:00:00', '2024-05-03 10:00:00', '  <p> </p> ', '1', 'comment', 0, 0),
    (12, 105, '', '', '', '', '2015-03-02 12:00:00', '0000-00-00 00:00:00', 'Ein &lt;b&gt;alter&lt;/b&gt; Kommentar', '1', 'comment', 0, 0);

CREATE USER 'nexura_import'@'%' IDENTIFIED BY 'nur-lesen';
GRANT SELECT ON test.* TO 'nexura_import'@'%';

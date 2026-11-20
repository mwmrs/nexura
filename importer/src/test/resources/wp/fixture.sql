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
    ('blogname', 'FamZ &amp; Freunde'),
    ('blogdescription', 'Das Familienzentrum'),
    ('timezone_string', ''),
    ('gmt_offset', '1'),
    ('posts_per_page', '12'),
    ('show_on_front', 'page'),
    ('page_on_front', '42'),
    ('permalink_structure', '/%year%/%monthnum%/%day%/%postname%/'),
    ('date_format', 'j. F Y');

CREATE USER 'nexura_import'@'%' IDENTIFIED BY 'nur-lesen';
GRANT SELECT ON test.* TO 'nexura_import'@'%';

package de.mwmrs.nexura.importer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.auth.PasswordHasher;
import de.mwmrs.nexura.core.setting.Setting;
import de.mwmrs.nexura.core.term.Taxonomy;
import de.mwmrs.nexura.core.term.Term;
import de.mwmrs.nexura.core.content.Content;
import de.mwmrs.nexura.core.content.ContentStatus;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.content.Visibility;
import de.mwmrs.nexura.core.importing.ImportedRedirects;
import de.mwmrs.nexura.core.importing.Outcome;
import de.mwmrs.nexura.core.media.Media;
import de.mwmrs.nexura.core.media.MediaFormat;
import de.mwmrs.nexura.core.media.MediaStorage;
import de.mwmrs.nexura.core.media.MediaVisibility;
import de.mwmrs.nexura.core.menu.Menu;
import de.mwmrs.nexura.core.menu.MenuItem;
import de.mwmrs.nexura.core.menu.MenuItem.TargetType;
import de.mwmrs.nexura.core.redirect.Redirect;
import de.mwmrs.nexura.core.testing.GarageTestResource;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import de.mwmrs.nexura.core.testing.VipsTestResource;
import de.mwmrs.nexura.core.user.AppUser;
import de.mwmrs.nexura.importer.report.ImportReport;
import de.mwmrs.nexura.importer.report.Step;
import de.mwmrs.nexura.importer.steps.ExtraDir;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Statement;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import org.junit.jupiter.api.MethodOrderer.OrderAnnotation;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

/**
 * Imports the invented WordPress data ({@code wp/fixture.sql}) into the seeded test database.
 * The methods build on each other: dry run, first run, second run, partial and failing runs.
 */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
@WithTestResource(GarageTestResource.class)
@WithTestResource(VipsTestResource.class)
@TestMethodOrder(OrderAnnotation.class)
class WordPressImportTest {

    private static final String PASSWORD = "korrekt Pferd Batterie";

    /** The report of the first real run, checked by several methods. */
    private static ImportReport lastReport;

    @Inject
    Importer importer;

    @Inject
    EntityManager entityManager;

    @Inject
    PasswordHasher hasher;

    @Inject
    MediaStorage storage;

    @Inject
    ImportedRedirects redirects;

    /** The migrator role, which may create tables (the comments plugin's own migration). */
    @Inject
    @DataSource("migration")
    AgroalDataSource migration;

    @Test
    @Order(1)
    void dryRunWritesNothing() {
        Map<String, Long> before = counts();
        ImportReport report = importer.run(options(true, EnumSet.allOf(Step.class), "wp_"));

        assertFalse(report.failed(), report.markdown());
        assertEquals(before, counts());
        assertEquals(8, report.section(Step.USERS).counts().get("neu angelegt"));
        assertEquals(8, report.section(Step.MEDIA).counts().get("neu angelegt"));
        assertEquals(11, report.section(Step.CONTENT).counts().get("neu angelegt"));
        assertEquals(1, report.section(Step.MENUS).counts().get("neu angelegt"));
        assertEquals(13, report.section(Step.REDIRECTS).counts().get("neu angelegt"));
        assertTrue(report.markdown().contains("Probelauf"));
        assertNoPersonalData(report);
    }

    @Test
    @Order(2)
    void importsUsersTermsAndSettings() {
        long usersBefore = count("select count(u) from AppUser u");
        // the seed menu leaves the footer location free; one old address already has a redirect
        inTx(() -> entityManager.createNativeQuery("UPDATE menu SET location = NULL WHERE location = 'footer'")
                .executeUpdate());
        inTx(() -> entityManager.createNativeQuery("INSERT INTO redirect (source_path, target_path, status_code)"
                + " VALUES ('/schlagwort/kunst-kultur', '/anders', 302)").executeUpdate());
        ImportReport report = importer.run(options(false, EnumSet.allOf(Step.class), "wp_"));
        lastReport = report;
        String text = report.markdown();
        assertFalse(report.failed(), text);
        assertNoPersonalData(report);

        // users: 8 new, 2 linked to seed accounts, 1 skipped (username and e-mail of two accounts)
        Map<String, Integer> users = report.section(Step.USERS).counts();
        assertEquals(8, users.get("neu angelegt"));
        assertEquals(2, users.get("mit Vorhandenem verknüpft"));
        assertEquals(1, users.get("übersprungen"));
        assertEquals(usersBefore + 8, count("select count(u) from AppUser u"));

        AppUser mila = user("mila");
        assertEquals(Role.ADMIN, mila.role);
        assertTrue(mila.active);
        assertEquals("wp_phpass", mila.passwordScheme);
        assertTrue(mila.mustChangePassword);
        assertEquals("Mila Mertens", mila.displayName);
        assertEquals("2015-03-01T10:00Z", inTx(() -> entityManager.find(AppUser.class, mila.id).createdAt)
                .withOffsetSameInstant(java.time.ZoneOffset.UTC).toString());
        assertTrue(hasher.verify(PASSWORD, mila.passwordHash, mila.passwordScheme));

        AppUser joerg = user("joerg");
        assertEquals(Role.EDITOR, joerg.role);
        assertEquals("joerg-schmidt", joerg.slug);
        assertEquals("wp_bcrypt", joerg.passwordScheme);
        assertTrue(hasher.verify(PASSWORD, joerg.passwordHash, joerg.passwordScheme));

        AppUser leser = user("leser");
        assertEquals(Role.MEMBER, leser.role);
        assertEquals("wp_md5", leser.passwordScheme);
        assertFalse(leser.mustChangePassword);
        assertTrue(hasher.verify("password", leser.passwordHash, leser.passwordScheme));

        AppUser gast = user("gast");
        assertEquals(Role.MEMBER, gast.role);
        assertFalse(gast.active);
        assertNull(gast.passwordHash);
        assertNull(gast.passwordScheme);
        assertEquals("gast", gast.displayName);

        assertEquals(Role.EDITOR, user("multi").role);
        assertFalse(user("shop").active);
        assertFalse(user("objekt").active);
        assertEquals(Role.AUTHOR, user("anna@famz.test").role);

        // seed accounts are linked, not changed
        AppUser admin = user("admin");
        assertEquals("admin@example.test", admin.email);
        assertEquals("argon2id", admin.passwordScheme);
        assertEquals(Role.EDITOR, user("redaktion").role);
        assertTrue(text.contains("WP-Benutzer 3 („Admin“): mit dem vorhandenen Konto „admin“ verknüpft (gleicher Benutzername)"), text);
        assertTrue(text.contains("WP-Benutzer 5 („autorin“): Benutzername und E-Mail-Adresse gehören zu zwei verschiedenen"), text);
        assertFalse(text.contains("anna"), text);
        assertTrue(text.contains("unbekannte Rolle „shop_manager“"), text);
        assertTrue(text.contains("WP-Benutzer 11 („objekt“): Rollenangabe leer oder nicht lesbar"), text);

        // audit log: one entry per created account, nothing from the dry run
        assertEquals(8L, count("select count(*) from security_event where type = 'user_imported'", true));

        // terms
        Map<String, Integer> terms = report.section(Step.TERMS).counts();
        assertEquals(8, terms.get("neu angelegt"));
        assertEquals(1, terms.get("mit Vorhandenem verknüpft"));
        Term big = term(Taxonomy.CATEGORY, "groessere-projekte").orElseThrow();
        Term sub = term(Taxonomy.CATEGORY, "unterprojekt").orElseThrow();
        Term deep = term(Taxonomy.CATEGORY, "tief-unten").orElseThrow();
        assertEquals("Größere Projekte", big.name);
        assertEquals(big.id, sub.parentId);
        assertEquals(sub.id, deep.parentId);
        assertEquals("Ein Unterprojekt & mehr", sub.description);
        assertEquals("Kunst & Kultur", term(Taxonomy.TAG, "kunst-kultur").orElseThrow().name);
        assertTrue(term(Taxonomy.TAG, "cafe").isPresent());
        assertTrue(term(Taxonomy.CATEGORY, "hauptmenue").isEmpty());
        Term a = term(Taxonomy.CATEGORY, "kreis-a").orElseThrow();
        Term b = term(Taxonomy.CATEGORY, "kreis-b").orElseThrow();
        assertNull(b.parentId);
        assertEquals(b.id, a.parentId);
        assertTrue(text.contains("Kategorie 9 („Kreis B“): Kategorien verweisen im Kreis"), text);
        // the seed term "vereinsleben" is linked and keeps its (empty) description
        assertNull(term(Taxonomy.CATEGORY, "vereinsleben").orElseThrow().description);
        assertTrue(text.contains("„gr%c3%b6%c3%9fere-projekte“ → „groessere-projekte“"), text);

        // settings
        assertEquals("FamZ & Freunde", setting("site.title"));
        assertEquals("Das Familienzentrum", setting("site.tagline"));
        assertEquals("Etc/GMT-1", setting("site.timezone"));
        assertEquals("12", setting("reading.posts_per_page"));
        assertEquals(Long.toString(imported("page", 200).id), setting("reading.front_page_public"));
        assertTrue(text.contains("Permalink-Struktur „/%year%/%monthnum%/%day%/%postname%/“ passt zu keinem"), text);
        assertTrue(text.contains("Datumsformat „j. F Y“"), text);
        // the comments plugin is not enabled in this database (the app never ran)
        assertTrue(text.contains("Das Plugin „comments“ ist nicht aktiv"), text);
        assertTrue(report.section(Step.COMMENTS).counts().isEmpty());
    }

    @Test
    @Order(3)
    void importsMediaAndContent() throws IOException {
        String text = lastReport.markdown();

        // media: foto, bild, flyer, geheim, folge, film (converted) and two files outside the media library; kopie has the bytes of foto; the rest is reported
        Map<String, Integer> media = lastReport.section(Step.MEDIA).counts();
        assertEquals(8, media.get("neu angelegt"), text);
        assertEquals(1, media.get("mit Vorhandenem verknüpft"), text);
        assertEquals(7, media.get("übersprungen"), text);
        assertTrue(text.contains("Medium 21 („2024/05/roh.mov“): kein erlaubter Dateityp (Audio und Video: vorher"), text);
        assertTrue(text.contains("Datei „/wp-content/pcloud/videos/fehlt.mp4“: Datei fehlt oder liegt außerhalb"), text);
        assertTrue(text.contains("Datei „/wp-content/pcloud/ausbruch.mp4“: Datei fehlt oder liegt außerhalb"), text);
        assertTrue(text.contains("- /wp-content/pcloud/unbenutzt.mp4"), text);
        assertTrue(text.contains("Medium 14 („2024/05/logo.svg“): SVG wird nicht importiert"), text);
        assertTrue(text.contains("Medium 17 („2024/05/kaputt.jpg“): beschädigt"), text);
        assertTrue(text.contains("Medium 18 („../geheim.txt“): Datei fehlt oder liegt außerhalb"), text);
        assertTrue(text.contains("Medium 19 („2024/05/gibt-es-nicht.jpg“): Datei fehlt"), text);
        Media foto = medium("foto.jpg");
        assertEquals("Kinder beim Basteln", foto.altText);
        assertEquals("Ein Foto", foto.caption);
        assertEquals(user("mila").id, foto.uploadedBy);
        assertTrue(storage.get(foto.storageKey).isPresent());
        assertEquals(MediaVisibility.PUBLIC, foto.visibility);
        // audio and video
        Media folge = medium("folge.mp3");
        assertEquals(MediaFormat.MP3, folge.format);
        assertEquals(MediaVisibility.PUBLIC, folge.visibility);
        assertEquals(Files.size(uploads().resolve("2024/05/folge.mp3")), folge.sizeBytes);
        assertEquals(folge.sizeBytes, storage.get(folge.storageKey).orElseThrow().length);
        assertEquals(MediaFormat.MP4, medium("film.mp4").format);
        assertEquals(MediaVisibility.PUBLIC, medium("Fest Umzug.mp4").visibility);
        assertEquals(MediaVisibility.PROTECTED, medium("privat.m4a").visibility);
        assertEquals(1L, count("select count(*) from import_mapping where source_type = 'attachment'"
                + " and source_id = '/wp-content/pcloud/videos/Fest Umzug.mp4'", true));
        // only used by the private post
        assertEquals(MediaVisibility.PROTECTED, medium("geheim.webp").visibility);
        // only linked, from a public post
        assertEquals(MediaVisibility.PUBLIC, medium("flyer.pdf").visibility);

        // content: 8 posts and 3 pages; no revision, auto-draft or trash
        assertEquals(11, lastReport.section(Step.CONTENT).counts().get("neu angelegt"), text);
        // content needs an author: without an imported one, the first admin owns it
        long admin = user("admin").id;
        assertEquals(admin, imported("post", 109).authorId);
        assertEquals(admin, imported("post", 110).authorId);
        assertTrue(text.contains("Beitrag 110 („Ohne Autor B“): Autor nicht importiert, dem ersten Admin zugeordnet"), text);
        Content post = content(ContentType.POST, "bilder-mehr");
        assertEquals("Bilder & mehr", post.title);
        assertEquals(ContentStatus.PUBLISHED, post.status);
        assertEquals(Visibility.PUBLIC, post.visibility);
        assertEquals(user("mila").id, post.authorId);
        assertEquals(foto.id, post.featuredMediaId);
        assertEquals("2024-05-02T10:00Z", post.publishedAt.withOffsetSameInstant(java.time.ZoneOffset.UTC).toString());
        String body = post.body.toString();
        assertTrue(body.contains("\"href\":\"/verein/vorstand/\""), body);
        assertTrue(body.contains("\"href\":\"/?p=105\""), body);
        assertTrue(body.contains("\"href\":\"/media/" + medium("flyer.pdf").publicId + "/original.pdf\""), body);
        assertTrue(body.contains("Video „roh.mov“ wurde nicht übernommen."), body);
        assertTrue(body.contains("Video „fehlt.mp4“ wurde nicht übernommen."), body);
        assertTrue(body.contains("Folge 1"), body);
        assertTrue(body.contains("datawrapper.dwcdn.net/AbC12/3/"), body);
        // height and title of the chart from the cached oEmbed answer
        assertTrue(body.contains("\"height\":476"), body);
        assertTrue(body.contains("\"title\":\"Erfundenes Diagramm\""), body);
        assertFalse(body.contains("famz.test"), body);
        assertFalse(body.contains("wp-content"), body);
        assertEquals(List.of("image", "gallery", "audio", "video", "video", "embed", "columns"), types(post.body).stream()
                .filter(t -> !t.equals("paragraph")).toList());
        assertEquals(3L, count("select count(*) from content_term where content_id = " + post.id, true));
        // image, gallery, the linked PDF, audio and two videos
        assertEquals(6L, count("select count(*) from content_media where content_id = " + post.id, true));
        assertTrue(text.contains("Beitrag 100 („Bilder & mehr“): Block „latest-posts“"), text);

        Content secret = content(ContentType.POST, "nur-fuer-uns");
        assertEquals(Visibility.RESTRICTED, secret.visibility);
        assertEquals(ContentStatus.PUBLISHED, secret.status);
        assertFalse(secret.commentsEnabled);
        Content password = content(ContentType.POST, "mit-passwort");
        assertEquals(Visibility.RESTRICTED, password.visibility);
        assertTrue(text.contains("### Passwortgeschützt (zur manuellen Freigabe) (1)\n\n- Beitrag 102 („Mit Passwort“)"), text);
        assertEquals(ContentStatus.SCHEDULED, content(ContentType.POST, "geplant").status);
        Content draft = content(ContentType.POST, "entwurf-ohne-slug");
        assertEquals(ContentStatus.DRAFT, draft.status);
        assertNull(draft.publishedAt);

        // not named in --public-ids
        assertEquals(Visibility.MEMBERS, draft.visibility);
        assertEquals(Visibility.MEMBERS, content(ContentType.POST, "geplant").visibility);
        assertTrue(text.contains("- 7 public (aus WordPress"), text);
        assertTrue(text.contains("- 2 members (aus WordPress"), text);
        assertTrue(text.contains("- 2 restricted (aus WordPress"), text);
        assertTrue(text.contains("Beitrag 102 („Mit Passwort“): in --public-ids genannt, bleibt aber geschützt"), text);
        assertTrue(text.contains("--public-ids: kein Beitrag und keine Seite mit der ID 9999"), text);

        Content classic = content(ContentType.POST, "klassisch");
        assertEquals("Ein Auszug", classic.excerpt);
        assertEquals(List.of("paragraph", "image", "gallery", "embed", "paragraph"), types(classic.body));
        assertTrue(text.contains("[contact-form-7]"), text);

        Content verein = imported("page", 200);
        Content vorstand = imported("page", 201);
        assertEquals("vorstand", vorstand.slug);
        assertEquals(verein.id, vorstand.parentId);
        assertEquals(2, vorstand.menuOrder);
        assertNull(imported("page", 202).parentId);

        // no address of the old site anywhere in the database
        assertEquals(0L, count("SELECT count(*) FROM content WHERE body::text ~* 'famz\\.test|wp-content'"
                + " OR coalesce(body_legacy_html, '') ~* 'famz\\.test|wp-content' OR coalesce(excerpt, '') ~* 'famz\\.test'", true));
        assertEquals(0L, count("SELECT count(*) FROM media WHERE coalesce(alt_text, '') || coalesce(caption, '')"
                + " ~* 'famz\\.test'", true));
        assertEquals(0L, count("SELECT count(*) FROM setting WHERE value::text ~* 'famz\\.test'", true));
    }

    @Test
    @Order(4)
    void importsMenusAndRedirects() {
        String text = lastReport.markdown();

        // menus: "Hauptmenü" has the name of the seed menu and is linked; "Service" is created
        Map<String, Integer> menus = lastReport.section(Step.MENUS).counts();
        assertEquals(1, menus.get("neu angelegt"), text);
        assertEquals(1, menus.get("mit Vorhandenem verknüpft"), text);
        Menu main = menu("Hauptmenü");
        assertEquals("primary", main.location);
        assertEquals(0L, main.version);
        Menu service = menu("Service");
        assertEquals("footer", service.location);
        List<MenuItem> items = items(service.id);
        assertEquals(List.of("Verein", "Unser Vorstand", "Ebene 3", "Ebene 4", "Ebene 5", "Größere Projekte",
                "Kontakt", "Partner"), items.stream().map(i -> i.label).toList());
        MenuItem verein = items.get(0);
        assertEquals(TargetType.CONTENT, verein.targetType);
        assertEquals(imported("page", 200).id, verein.targetId);
        assertNull(verein.parentId);
        assertEquals(verein.id, items.get(1).parentId);
        assertEquals(items.get(1).id, items.get(2).parentId);
        // deeper than four levels: lifted to the fourth, below "Ebene 3"
        assertEquals(items.get(2).id, items.get(3).parentId);
        assertEquals(items.get(2).id, items.get(4).parentId);
        assertEquals(TargetType.TERM, items.get(5).targetType);
        assertEquals(term(Taxonomy.CATEGORY, "groessere-projekte").orElseThrow().id, items.get(5).targetId);
        assertEquals("/kontakt", items.get(6).url);
        assertEquals("https://partner.example/", items.get(7).url);
        assertTrue(items.get(7).openInNewTab);
        assertTrue(text.contains("Menü „Service“: Eintrag „Weg“: Ziel nicht importiert (page 999), mit einem Untereintrag"),
                text);
        assertTrue(text.contains("Eintrag „Ebene 5“ liegt tiefer als 4 Ebenen"), text);
        assertTrue(text.contains("1 Navigationsmenüs des Block-Editors"), text);

        // redirects from the old addresses (date with day) to the new ones
        Map<String, Integer> redirects = lastReport.section(Step.REDIRECTS).counts();
        assertEquals(12, redirects.get("neu angelegt"), text);
        assertEquals(1, redirects.get("in Nexura geändert, beibehalten"), text);
        // scheduled, draft
        assertEquals(2, redirects.get("keine Weiterleitung (nicht veröffentlicht)"), text);
        // content is named, its address is not stored (#70)
        assertEquals(content(ContentType.POST, "bilder-mehr").id, redirect("/2024/05/02/bilder-mehr").contentId);
        assertNull(redirect("/2024/05/02/bilder-mehr").targetPath);
        assertEquals(301, redirect("/2024/05/02/bilder-mehr").statusCode);
        assertEquals(content(ContentType.POST, "klassisch").id, redirect("/2015/03/01/klassisch").contentId);
        assertEquals("/category/groessere-projekte", redirect("/category/gr%C3%B6%C3%9Fere-projekte").targetPath);
        assertEquals("/category/tief-unten",
                redirect("/category/gr%C3%B6%C3%9Fere-projekte/unterprojekt/tief-unten").targetPath);
        assertEquals("/tag/cafe", redirect("/schlagwort/caf%C3%A9").targetPath);
        assertEquals("/anders", redirect("/schlagwort/kunst-kultur").targetPath);
        // private and password-protected content: the app decides who may follow it
        assertEquals(2L, count("select count(*) from redirect where content_id is not null and target_path is null"
                + " and (source_path like '%nur-fuer-uns%' or source_path like '%mit-passwort%')", true));
        assertEquals(0L, count("select count(*) from redirect where source_path like '%geplant%'", true));
        // pages keep their addresses: no redirect
        assertEquals(0L, count("select count(*) from redirect where source_path like '/verein%'", true));
    }

    @Test
    @Order(5)
    void secondRunUpdatesOnlyUntouchedAccounts() throws Exception {
        // an editor saves the classic post in Nexura
        inTx(() -> entityManager.createNativeQuery("UPDATE content SET updated_by = author_id, title = 'In Nexura'"
                + " WHERE slug = 'klassisch'").executeUpdate());
        // mila logs in (old password replaced by Argon2id) and is renamed in Nexura
        String argon = hasher.hash(PASSWORD);
        inTx(() -> entityManager.createNativeQuery("UPDATE app_user SET last_login_at = now(), password_hash = ?1,"
                        + " password_scheme = 'argon2id', must_change_password = false, display_name = 'Mila N.'"
                        + " WHERE username = 'mila'").setParameter(1, argon).executeUpdate());
        WordPressSource.execute(
                "UPDATE wp_users SET display_name = 'Mila aus WP' WHERE ID = 1",
                "UPDATE wp_users SET display_name = 'Lea Neu' WHERE ID = 6",
                "UPDATE wp_usermeta SET meta_value = 'a:1:{s:6:\"editor\";b:1;}' WHERE user_id = 6"
                        + " AND meta_key = 'wp_capabilities'",
                "UPDATE wp_terms SET name = 'Größere Vorhaben' WHERE term_id = 3",
                "UPDATE wp_options SET option_value = 'posts' WHERE option_name = 'show_on_front'",
                "UPDATE wp_posts SET post_title = 'Neu aus WP' WHERE ID IN (100, 105)",
                "UPDATE wp_postmeta SET meta_value = 'Basteln mit Kindern' WHERE post_id = 10"
                        + " AND meta_key = '_wp_attachment_image_alt'");
        // an admin deactivates multi before its first login
        inTx(() -> entityManager.createNativeQuery("UPDATE app_user SET active = false WHERE username = 'multi'")
                .executeUpdate());
        inTx(() -> entityManager.createNativeQuery("INSERT INTO security_event (type, user_id, details)"
                + " SELECT 'user_deactivated', id, '{}'::jsonb FROM app_user WHERE username = 'multi'").executeUpdate());
        Map<String, Long> before = counts();
        long leserVersion = user("leser").version;
        long redirectsBefore = count("select count(*) from redirect", true);
        long pageVersion = imported("page", 201).version;
        // as an importer before #70 left it
        inTx(() -> entityManager.createNativeQuery("UPDATE redirect SET content_id = NULL, target_path ="
                + " '/2024/05/bilder-mehr' WHERE source_path = '/2024/05/02/bilder-mehr'").executeUpdate());

        ImportReport report = importer.run(options(false, EnumSet.allOf(Step.class), "wp_"));
        String text = report.markdown();
        assertFalse(report.failed(), text);
        assertEquals(before.get("users"), counts().get("users"));
        assertEquals(before.get("terms"), counts().get("terms"));
        assertNull(report.section(Step.USERS).counts().get("neu angelegt"));
        assertNull(report.section(Step.TERMS).counts().get("neu angelegt"));

        AppUser mila = user("mila");
        assertEquals("Mila N.", mila.displayName);
        assertEquals("argon2id", mila.passwordScheme);
        assertEquals(argon, mila.passwordHash);
        assertFalse(mila.mustChangePassword);
        assertTrue(text.contains("WP-Benutzer 1 („mila“): seit dem Import in Nexura verwendet, nicht aktualisiert"
                + " (abweichend: Anzeigename)"), text);

        AppUser leser = user("leser");
        assertEquals("Lea Neu", leser.displayName);
        assertEquals(leserVersion + 1, leser.version);
        // promoted in WordPress before the first login: must replace the old password
        assertEquals(Role.EDITOR, leser.role);
        assertTrue(leser.mustChangePassword);
        assertFalse(user("multi").active);
        assertTrue(text.contains("WP-Benutzer 8 („multi“): seit dem Import in Nexura verwendet, nicht aktualisiert"
                + " (abweichend: Rolle)"), text);
        assertEquals(1, report.section(Step.USERS).counts().get("aktualisiert"));
        assertEquals("Größere Vorhaben", term(Taxonomy.CATEGORY, "groessere-projekte").orElseThrow().name);
        assertEquals("posts", setting("reading.front_page_public"));
        assertEquals(8L, count("select count(*) from security_event where type = 'user_imported'", true));

        assertEquals(before.get("media"), counts().get("media"));
        assertEquals(before.get("content"), counts().get("content"));
        assertNull(report.section(Step.MEDIA).counts().get("neu angelegt"));
        assertNull(report.section(Step.CONTENT).counts().get("neu angelegt"));
        // the files of audio and video and those outside the media library are recognised as well
        assertEquals(7, report.section(Step.MEDIA).counts().get("unverändert"), text);
        assertEquals("Neu aus WP", content(ContentType.POST, "bilder-mehr").title);
        assertEquals("In Nexura", content(ContentType.POST, "klassisch").title);
        assertTrue(text.contains("Beitrag 105 („Neu aus WP“): seit dem Import in Nexura bearbeitet"), text);
        assertEquals("Basteln mit Kindern", medium("foto.jpg").altText);
        // unchanged content is not written again (no new version, no conflict for open editors)
        assertEquals(pageVersion, imported("page", 201).version);

        // the category was renamed in WordPress: the untouched menu follows, with a new version
        assertEquals(1, report.section(Step.MENUS).counts().get("aktualisiert"), text);
        assertEquals("Größere Vorhaben", items(menu("Service").id).get(5).label);
        assertEquals(1L, menu("Service").version);
        assertEquals(11, report.section(Step.REDIRECTS).counts().get("unverändert"), text);
        assertEquals(1, report.section(Step.REDIRECTS).counts().get("aktualisiert"), text);
        assertEquals(content(ContentType.POST, "bilder-mehr").id, redirect("/2024/05/02/bilder-mehr").contentId);
        assertEquals(redirectsBefore, count("select count(*) from redirect", true));
    }

    @Test
    @Order(8)
    void menuChangedInNexuraIsKept() throws Exception {
        inTx(() -> entityManager.createNativeQuery("UPDATE menu SET version = version + 1, name = 'Service neu'"
                + " WHERE name = 'Service'").executeUpdate());
        WordPressSource.execute("UPDATE wp_posts SET post_title = 'Kontakt aus WP' WHERE ID = 303");
        ImportReport report = importer.run(options(false, EnumSet.of(Step.MENUS), "wp_"));
        assertEquals(1, report.section(Step.MENUS).counts().get("in Nexura geändert, beibehalten"), report.markdown());
        assertEquals("Kontakt", items(menu("Service neu").id).get(6).label);
    }

    @Test
    @Order(9)
    void importsCommentsOnceThePluginIsEnabled() throws Exception {
        // what the app does at startup with the plugin enabled: its migration, its state
        String migrationSql = Files.readString(Path.of(
                "../plugins/comments/src/main/resources/db/plugins/comments/V1__comments.sql"));
        try (Connection connection = migration.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("SET search_path TO nexura");
            statement.execute(migrationSql);
        }
        inTx(() -> entityManager.createNativeQuery("INSERT INTO plugin (id, enabled) VALUES ('comments', true)")
                .executeUpdate());

        ImportReport report = importer.run(options(false, EnumSet.of(Step.COMMENTS), "wp_"));
        String text = report.markdown();
        assertFalse(report.failed(), text);
        Map<String, Integer> counts = report.section(Step.COMMENTS).counts();
        assertEquals(9, counts.get("neu angelegt"), text);
        assertEquals(1, counts.get("verworfen (Ping- oder Trackback)"), text);
        assertEquals(1, counts.get("verworfen (mit dem Beitrag gelöscht)"), text);
        assertEquals(1, counts.get("übersprungen (Inhalt nicht importiert)"), text);
        assertEquals(1, counts.get("übersprungen"), text);
        assertTrue(text.contains("Kommentar 4: tiefer als 3 Ebenen, weiter oben eingehängt"), text);
        assertNoPersonalData(report);
        assertFalse(text.contains("gast.example"), text);

        long post = content(ContentType.POST, "bilder-mehr").id;
        assertEquals(8L, count("select count(*) from plg_comments_comment where content_id = " + post, true));
        assertEquals(0L, count("select count(*) from plg_comments_comment where ip_hash is not null", true));
        Object[] first = comment(1);
        assertEquals("Toller Beitrag!\n\nMehr dazu beim Verein (/verein/) und & unter https://partner.example/x.",
                first[0]);
        assertEquals(user("mila").id, ((Number) first[1]).longValue());
        assertEquals("approved", first[2]);
        assertEquals(0, ((Number) first[3]).intValue());
        assertNull(first[4]);
        Object[] guest = comment(2);
        assertEquals("Antwort\nin zwei Zeilen", guest[0]);
        assertNull(guest[1]);
        assertEquals("gisela@gast.example", guest[4]);
        assertEquals("https://gisela.example", guest[5]);
        assertEquals(1, ((Number) guest[3]).intValue());
        // too deep for maxDepth 3: hangs on comment 2, the deepest allowed ancestor
        Object[] deep = comment(4);
        assertEquals(2, ((Number) deep[3]).intValue());
        assertEquals(commentId(2), ((Number) deep[6]).longValue());
        assertEquals("pending", comment(5)[2]);
        assertEquals("spam", comment(6)[2]);
        assertEquals("trash", comment(7)[2]);
        Object[] old = comment(12);
        assertEquals("Anonym", old[7]);
        assertEquals("Ein <b>alter</b> Kommentar", old[0]);

        // a second run adds nothing and restores nothing deleted in Nexura
        inTx(() -> entityManager.createNativeQuery("DELETE FROM plg_comments_comment WHERE id = " + commentId(6))
                .executeUpdate());
        ImportReport again = importer.run(options(false, EnumSet.of(Step.COMMENTS), "wp_"));
        assertEquals(8, again.section(Step.COMMENTS).counts().get("unverändert"), again.markdown());
        assertEquals(1, again.section(Step.COMMENTS).counts().get("in Nexura geändert, beibehalten"), again.markdown());
        assertNull(again.section(Step.COMMENTS).counts().get("neu angelegt"));
    }

    @Test
    @Order(6)
    void runsOnlyTheSelectedSteps() throws Exception {
        WordPressSource.execute("UPDATE wp_options SET option_value = 'Nur Begriffe' WHERE option_name = 'blogname'",
                "INSERT INTO wp_terms (term_id, name, slug) VALUES (20, 'Neu', 'neu')",
                "INSERT INTO wp_term_taxonomy (term_taxonomy_id, term_id, taxonomy, description, parent)"
                        + " VALUES (20, 20, 'post_tag', '', 0)");
        ImportReport report = importer.run(options(false, EnumSet.of(Step.TERMS), "wp_"));
        assertFalse(report.failed(), report.markdown());
        assertEquals(Set.of(), report.section(Step.USERS).counts().keySet());
        assertTrue(term(Taxonomy.TAG, "neu").isPresent());
        assertEquals("FamZ & Freunde", setting("site.title"));
    }

    @Test
    @Order(7)
    void failingStepIsReportedAndStopsTheRun() {
        Map<String, Long> before = counts();
        ImportReport report = importer.run(options(false, EnumSet.allOf(Step.class), "xy_"));
        assertTrue(report.failed());
        assertTrue(report.markdown().contains("**Fehler:**"), report.markdown());
        assertTrue(report.section(Step.TERMS).counts().isEmpty());
        assertEquals(before, counts());
    }

    @Test
    @Order(10)
    void redirectsFollowAPermalinkPatternTakenOverInTheSameRun() throws Exception {
        WordPressSource.execute("UPDATE wp_options SET option_value = '/%postname%/' WHERE option_name = 'permalink_structure'");
        long before = count("select count(*) from redirect", true);
        ImportReport report = importer.run(options(false, EnumSet.of(Step.SETTINGS, Step.REDIRECTS), "wp_"));
        String text = report.markdown();
        assertFalse(report.failed(), text);
        assertEquals("/{slug}", setting("permalink.post_pattern"));
        // old and new addresses are the same for the 6 posts now (plus 3 pages, 2 categories)
        assertEquals(11, report.section(Step.REDIRECTS).counts().get("keine Weiterleitung nötig"), text);
        // only the tag added in runsOnlyTheSelectedSteps is new
        assertEquals(1, report.section(Step.REDIRECTS).counts().get("neu angelegt"), text);
        assertEquals("/tag/neu", redirect("/schlagwort/neu").targetPath);
        assertEquals(before + 1, count("select count(*) from redirect", true));
        assertEquals(0L, count("select count(*) from redirect where source_path = '/bilder-mehr'", true));
    }

    @Test
    @Order(11)
    void mediaArePublicOnlyWhileGuestsReadContentThatUsesThem() {
        Content post = content(ContentType.POST, "bilder-mehr");
        Content draft = content(ContentType.POST, "entwurf-ohne-slug");
        Content parent = imported("page", 200);
        Content child = imported("page", 201);
        long bild = medium("bild.png").id;
        long flyer = medium("flyer.pdf").id;
        // edited in Nexura, so that the importer keeps visibility and references
        sql("UPDATE content SET updated_by = author_id WHERE id IN (" + post.id + ", " + draft.id + ", " + parent.id
                + ", " + child.id + ")");
        sql("UPDATE content SET visibility = 'members' WHERE id IN (" + post.id + ", " + parent.id + ")");
        // the public classic post (edited before) keeps only foto, not bild
        sql("DELETE FROM content_media WHERE media_id = " + bild + " AND content_id = "
                + content(ContentType.POST, "klassisch").id);
        // a public draft and a page that inherits from a members page open nothing to guests
        sql("UPDATE content SET acl_inherit = true, parent_id = " + parent.id + ", visibility = 'public' WHERE id = "
                + child.id);
        sql("UPDATE content SET visibility = 'public' WHERE id = " + draft.id);
        sql("INSERT INTO content_media (content_id, media_id) VALUES (" + draft.id + ", " + bild + "), (" + child.id
                + ", " + flyer + ")");

        ImportReport report = importer.run(options(false, EnumSet.of(Step.CONTENT), "wp_"));
        assertFalse(report.failed(), report.markdown());
        assertEquals(MediaVisibility.PROTECTED, medium("bild.png").visibility);
        assertEquals(MediaVisibility.PROTECTED, medium("flyer.pdf").visibility);
        // still used by the public classic post
        assertEquals(MediaVisibility.PUBLIC, medium("foto.jpg").visibility);
        assertTrue(report.markdown().contains("5 bisher öffentliche Medien sind jetzt geschützt"), report.markdown());

        sql("UPDATE content SET visibility = 'public' WHERE id = " + parent.id);
        ImportReport again = importer.run(options(false, EnumSet.of(Step.CONTENT), "wp_"));
        assertEquals(MediaVisibility.PUBLIC, medium("flyer.pdf").visibility, again.markdown());
        assertEquals(MediaVisibility.PROTECTED, medium("bild.png").visibility);

        // nothing left to change
        long version = medium("flyer.pdf").version;
        importer.run(options(false, EnumSet.of(Step.CONTENT), "wp_"));
        assertEquals(version, medium("flyer.pdf").version);
    }

    @Test
    @Order(12)
    void newMediaAreProtectedUntilTheContentStep() throws Exception {
        byte[] pdf = Files.readAllBytes(uploads().resolve("2024/05/flyer.pdf"));
        byte[] other = java.util.Arrays.copyOf(pdf, pdf.length + 1);
        other[pdf.length] = '\n';
        Files.write(uploads().resolve("2024/05/neu.pdf"), other);
        WordPressSource.execute("INSERT INTO wp_posts (ID, post_author, post_date, post_date_gmt, post_content,"
                        + " post_title, post_excerpt, post_status, post_name, post_parent, post_type, post_mime_type)"
                        + " VALUES (30, 1, '2024-05-01 12:00:00', '2024-05-01 10:00:00', '', 'Neu', '', 'inherit',"
                        + " 'neu', 0, 'attachment', 'application/pdf')",
                "INSERT INTO wp_postmeta (post_id, meta_key, meta_value)"
                        + " VALUES (30, '_wp_attached_file', '2024/05/neu.pdf')");
        importer.run(options(false, EnumSet.of(Step.MEDIA), "wp_"));
        assertEquals(MediaVisibility.PROTECTED, medium("neu.pdf").visibility);
        ImportReport report = importer.run(options(false, EnumSet.of(Step.CONTENT), "wp_"));
        assertEquals(MediaVisibility.PROTECTED, medium("neu.pdf").visibility);
        assertTrue(report.markdown().contains("- neu.pdf"), report.markdown());
    }

    @Test
    @Order(13)
    void withoutExceptionsEverythingIsForMembers() throws Exception {
        WordPressSource.execute("UPDATE wp_options SET option_value = 'page' WHERE option_name = 'show_on_front'");
        assertEquals(Visibility.PUBLIC, imported("post", 109).visibility);
        sql("UPDATE content SET updated_by = NULL WHERE id = " + imported("page", 200).id);
        ImportReport report = importer.run(options(false, EnumSet.of(Step.CONTENT, Step.SETTINGS), "wp_", Set.of()));
        String text = report.markdown();
        assertFalse(report.failed(), text);
        assertEquals(Visibility.MEMBERS, imported("post", 109).visibility);
        assertEquals(Visibility.RESTRICTED, imported("post", 102).visibility);
        // edited in Nexura: keeps its visibility
        assertEquals(Visibility.PUBLIC, content(ContentType.POST, "klassisch").visibility);
        assertTrue(text.contains("- 0 public (aus WordPress"), text);
        assertTrue(text.contains("Startseite ist die WordPress-Seite 200, die Gäste nicht sehen"), text);
    }

    @Test
    @Order(14)
    void redirectsFromVeryLongAddresses() {
        String source = "/index.php/2025/02/19/" + "a".repeat(250);
        assertEquals(Outcome.CREATED, inTx(() -> redirects.put("wordpress", source, "/kurz", null)));
        assertEquals(Outcome.UNCHANGED, inTx(() -> redirects.put("wordpress", source, "/kurz", null)));
        assertEquals(Outcome.UPDATED, inTx(() -> redirects.put("wordpress", source, "/neu", null)));
        assertEquals("/neu", redirect(source).targetPath);
        // another long address with the same beginning is a record of its own
        assertEquals(Outcome.CREATED, inTx(() -> redirects.put("wordpress", source + "b", "/neu", null)));
    }

    @Test
    @Order(15)
    void duplicateFileKeepsOneSetOfTexts() {
        // kopie (15) has the bytes of foto (10) but no alt text; neither was touched in Nexura
        for (int run = 0; run < 2; run++) {
            ImportReport report = importer.run(options(false, EnumSet.of(Step.MEDIA), "wp_"));
            Map<String, Integer> media = report.section(Step.MEDIA).counts();
            String text = report.markdown();
            assertNull(media.get("in Nexura geändert, beibehalten"), text);
            assertNull(media.get("aktualisiert"), text);
            assertEquals(1, media.get("mit Vorhandenem verknüpft"), text);
            assertEquals("Basteln mit Kindern", medium("foto.jpg").altText);
        }

        // edited in Nexura: kept for both attachments
        inTx(() -> entityManager.createNativeQuery("UPDATE media SET version = version + 1, alt_text = 'Aus Nexura'"
                + " WHERE original_filename = 'foto.jpg'").executeUpdate());
        ImportReport report = importer.run(options(false, EnumSet.of(Step.MEDIA), "wp_"));
        assertEquals(2, report.section(Step.MEDIA).counts().get("in Nexura geändert, beibehalten"), report.markdown());
        assertEquals("Aus Nexura", medium("foto.jpg").altText);
    }

    @Test
    void masksAddressesInErrorMessages() {
        String message = Importer.safeMessage(new RuntimeException(new IllegalStateException(
                "Key (lower(email))=(jemand@famz.test) already exists.")));
        assertEquals("IllegalStateException: Key (lower(email))=(<E-Mail-Adresse>) already exists.", message);
    }

    /** Published content stays public, as named in {@code --public-ids}; 102 has a password, 9999 does not exist. */
    private static ImportOptions options(boolean dryRun, Set<Step> steps, String prefix) {
        return options(dryRun, steps, prefix, Set.of(100L, 102L, 105L, 109L, 110L, 200L, 201L, 202L, 9999L));
    }

    private static ImportOptions options(boolean dryRun, Set<Step> steps, String prefix, Set<Long> publicIds) {
        return new ImportOptions(WordPressSource.jdbcUrl(), WordPressSource.READ_ONLY_USER,
                WordPressSource.READ_ONLY_PASSWORD, prefix, Optional.of(uploads()), Optional.of(wp("replacements")),
                List.of(new ExtraDir("/wp-content/pcloud/", pcloud())), Optional.empty(), dryRun, false,
                publicIds, steps, Path.of("target"));
    }

    private void sql(String statement) {
        inTx(() -> entityManager.createNativeQuery(statement).executeUpdate());
    }

    private static Path uploads() {
        return wp("uploads");
    }

    /** With a symbolic link that leads outside. */
    private static Path pcloud() {
        Path dir = wp("pcloud");
        try {
            Path link = dir.resolve("ausbruch.mp4");
            if (!Files.isSymbolicLink(link)) {
                Files.createSymbolicLink(link, wp("draussen.mp4"));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return dir;
    }

    private static Path wp(String name) {
        try {
            return Path.of(WordPressImportTest.class.getResource("/wp/" + name).toURI());
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    private Media medium(String filename) {
        return inTx(() -> entityManager.createQuery("from Media m where m.originalFilename = ?1", Media.class)
                .setParameter(1, filename).getSingleResult());
    }

    private Content content(ContentType type, String slug) {
        return inTx(() -> entityManager.createQuery("from Content c where c.type = ?1 and c.slug = ?2", Content.class)
                .setParameter(1, type).setParameter(2, slug).getSingleResult());
    }

    private Content imported(String type, long wpId) {
        return inTx(() -> entityManager.find(Content.class, ((Number) entityManager.createNativeQuery(
                        "SELECT target_id FROM import_mapping WHERE source_system = 'wordpress' AND source_type = ?1"
                                + " AND source_id = ?2").setParameter(1, type).setParameter(2, Long.toString(wpId))
                .getSingleResult()).longValue()));
    }

    private Menu menu(String name) {
        return inTx(() -> entityManager.createQuery("from Menu m where m.name = ?1", Menu.class)
                .setParameter(1, name).getSingleResult());
    }

    /** Items depth first, as the admin shows them. */
    private List<MenuItem> items(long menuId) {
        List<MenuItem> all = inTx(() -> entityManager.createQuery("from MenuItem i where i.menuId = ?1"
                + " order by i.position, i.id", MenuItem.class).setParameter(1, menuId).getResultList());
        List<MenuItem> ordered = new java.util.ArrayList<>();
        addChildren(all, null, ordered);
        return ordered;
    }

    private static void addChildren(List<MenuItem> all, Long parent, List<MenuItem> out) {
        for (MenuItem item : all) {
            if (java.util.Objects.equals(item.parentId, parent)) {
                out.add(item);
                addChildren(all, item.id, out);
            }
        }
    }

    private Redirect redirect(String source) {
        return inTx(() -> entityManager.createQuery("from Redirect r where r.sourcePath = ?1", Redirect.class)
                .setParameter(1, source).getSingleResult());
    }

    private long commentId(long wpId) {
        return count("SELECT target_id FROM import_mapping WHERE source_system = 'wordpress'"
                + " AND source_type = 'comment' AND source_id = '" + wpId + "'", true);
    }

    /** body, user_id, status, depth, author_email, author_url, parent_id, author_name */
    private Object[] comment(long wpId) {
        long id = commentId(wpId);
        return inTx(() -> (Object[]) entityManager.createNativeQuery("SELECT body, user_id, status, depth,"
                + " author_email, author_url, parent_id, author_name FROM plg_comments_comment WHERE id = " + id)
                .getSingleResult());
    }

    private static List<String> types(JsonNode body) {
        return java.util.stream.StreamSupport.stream(body.path("content").spliterator(), false)
                .map(n -> n.path("type").asText()).toList();
    }

    private static void assertNoPersonalData(ImportReport report) {
        String text = report.markdown();
        for (String forbidden : List.of("@famz.test", "@example.test", "$P$", "$wp$", "$2y$", "5f4dcc3b")) {
            assertFalse(text.contains(forbidden), forbidden + " in\n" + text);
        }
    }

    private Map<String, Long> counts() {
        return Map.of(
                "users", count("select count(u) from AppUser u"),
                "terms", count("select count(t) from Term t"),
                "settings", count("select count(s) from Setting s"),
                "mappings", count("select count(*) from import_mapping", true),
                "media", count("select count(m) from Media m"),
                "content", count("select count(c) from Content c"),
                "events", count("select count(*) from security_event", true));
    }

    private long count(String jpql) {
        return inTx(() -> entityManager.createQuery(jpql, Long.class).getSingleResult());
    }

    private long count(String sql, boolean nativeQuery) {
        return inTx(() -> ((Number) entityManager.createNativeQuery(sql).getSingleResult()).longValue());
    }

    private AppUser user(String username) {
        return inTx(() -> entityManager.createQuery("from AppUser u where u.username = ?1", AppUser.class)
                .setParameter(1, username).getSingleResult());
    }

    private Optional<Term> term(Taxonomy taxonomy, String slug) {
        return inTx(() -> entityManager.createQuery("from Term t where t.taxonomy = ?1 and t.slug = ?2", Term.class)
                .setParameter(1, taxonomy).setParameter(2, slug).getResultStream().findFirst());
    }

    private String setting(String key) {
        return inTx(() -> Optional.ofNullable(entityManager.find(Setting.class, key)).map(s -> s.value.asText())
                .orElse(null));
    }

    private static <T> T inTx(Supplier<T> work) {
        return QuarkusTransaction.requiringNew().call(work::get);
    }
}

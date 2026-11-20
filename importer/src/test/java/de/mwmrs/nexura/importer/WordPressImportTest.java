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
import de.mwmrs.nexura.core.media.Media;
import de.mwmrs.nexura.core.media.MediaStorage;
import de.mwmrs.nexura.core.media.MediaVisibility;
import de.mwmrs.nexura.core.testing.GarageTestResource;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import de.mwmrs.nexura.core.testing.VipsTestResource;
import de.mwmrs.nexura.core.user.AppUser;
import de.mwmrs.nexura.importer.report.ImportReport;
import de.mwmrs.nexura.importer.report.Step;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import com.fasterxml.jackson.databind.JsonNode;
import java.net.URISyntaxException;
import java.nio.file.Path;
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

    @Test
    @Order(1)
    void dryRunWritesNothing() {
        Map<String, Long> before = counts();
        ImportReport report = importer.run(options(true, EnumSet.allOf(Step.class), "wp_"));

        assertFalse(report.failed(), report.markdown());
        assertEquals(before, counts());
        assertEquals(8, report.section(Step.USERS).counts().get("neu angelegt"));
        assertEquals(4, report.section(Step.MEDIA).counts().get("neu angelegt"));
        assertEquals(11, report.section(Step.CONTENT).counts().get("neu angelegt"));
        assertTrue(report.markdown().contains("Probelauf"));
        assertNoPersonalData(report);
    }

    @Test
    @Order(2)
    void importsUsersTermsAndSettings() {
        long usersBefore = count("select count(u) from AppUser u");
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
        assertTrue(text.contains("Dieser Schritt ist noch nicht verfügbar."), text);
    }

    @Test
    @Order(3)
    void importsMediaAndContent() {
        String text = lastReport.markdown();

        // media: foto, bild, flyer, geheim imported; kopie has the bytes of foto; the rest is reported
        Map<String, Integer> media = lastReport.section(Step.MEDIA).counts();
        assertEquals(4, media.get("neu angelegt"), text);
        assertEquals(1, media.get("mit Vorhandenem verknüpft"), text);
        assertEquals(5, media.get("übersprungen"), text);
        assertTrue(text.contains("Medium 13 („2024/05/folge.mp3“): Audio und Video werden nicht importiert"), text);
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
        // only used by the private post
        assertEquals(MediaVisibility.PROTECTED, medium("geheim.webp").visibility);
        // only linked, never in content_media: stays public so that it can be opened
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
        assertTrue(body.contains("Audio „folge.mp3“ wurde nicht übernommen."), body);
        assertTrue(body.contains("datawrapper.dwcdn.net/AbC12/3/"), body);
        // height and title of the chart from the cached oEmbed answer
        assertTrue(body.contains("\"height\":476"), body);
        assertTrue(body.contains("\"title\":\"Erfundenes Diagramm\""), body);
        assertFalse(body.contains("famz.test"), body);
        assertFalse(body.contains("wp-content"), body);
        assertEquals(List.of("image", "gallery", "embed", "columns"), types(post.body).stream()
                .filter(t -> !t.equals("paragraph")).toList());
        assertEquals(3L, count("select count(*) from content_term where content_id = " + post.id, true));
        assertEquals(2L, count("select count(*) from content_media where content_id = " + post.id, true));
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
        long pageVersion = imported("page", 201).version;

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
        assertEquals("Neu aus WP", content(ContentType.POST, "bilder-mehr").title);
        assertEquals("In Nexura", content(ContentType.POST, "klassisch").title);
        assertTrue(text.contains("Beitrag 105 („Neu aus WP“): seit dem Import in Nexura bearbeitet"), text);
        assertEquals("Basteln mit Kindern", medium("foto.jpg").altText);
        // unchanged content is not written again (no new version, no conflict for open editors)
        assertEquals(pageVersion, imported("page", 201).version);
    }

    @Test
    @Order(5)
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
    @Order(6)
    void failingStepIsReportedAndStopsTheRun() {
        Map<String, Long> before = counts();
        ImportReport report = importer.run(options(false, EnumSet.allOf(Step.class), "xy_"));
        assertTrue(report.failed());
        assertTrue(report.markdown().contains("**Fehler:**"), report.markdown());
        assertTrue(report.section(Step.TERMS).counts().isEmpty());
        assertEquals(before, counts());
    }

    @Test
    void masksAddressesInErrorMessages() {
        String message = Importer.safeMessage(new RuntimeException(new IllegalStateException(
                "Key (lower(email))=(jemand@famz.test) already exists.")));
        assertEquals("IllegalStateException: Key (lower(email))=(<E-Mail-Adresse>) already exists.", message);
    }

    private static ImportOptions options(boolean dryRun, Set<Step> steps, String prefix) {
        return new ImportOptions(WordPressSource.jdbcUrl(), WordPressSource.READ_ONLY_USER,
                WordPressSource.READ_ONLY_PASSWORD, prefix, Optional.of(uploads()), Optional.empty(), dryRun, false,
                steps, Path.of("target"));
    }

    private static Path uploads() {
        try {
            return Path.of(WordPressImportTest.class.getResource("/wp/uploads").toURI());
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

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
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import de.mwmrs.nexura.core.user.AppUser;
import de.mwmrs.nexura.importer.report.ImportReport;
import de.mwmrs.nexura.importer.report.Step;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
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
@TestMethodOrder(OrderAnnotation.class)
class WordPressImportTest {

    private static final String PASSWORD = "korrekt Pferd Batterie";

    @Inject
    Importer importer;

    @Inject
    EntityManager entityManager;

    @Inject
    PasswordHasher hasher;

    @Test
    @Order(1)
    void dryRunWritesNothing() {
        Map<String, Long> before = counts();
        ImportReport report = importer.run(options(true, EnumSet.allOf(Step.class), "wp_"));

        assertFalse(report.failed(), report.markdown());
        assertEquals(before, counts());
        assertEquals(8, report.section(Step.USERS).counts().get("neu angelegt"));
        assertTrue(report.markdown().contains("Probelauf"));
        assertNoPersonalData(report);
    }

    @Test
    @Order(2)
    void importsUsersTermsAndSettings() {
        long usersBefore = count("select count(u) from AppUser u");
        ImportReport report = importer.run(options(false, EnumSet.allOf(Step.class), "wp_"));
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
        assertEquals("widgets", setting("reading.front_page_public"));
        assertTrue(text.contains("Permalink-Struktur „/%year%/%monthnum%/%day%/%postname%/“ passt zu keinem"), text);
        assertTrue(text.contains("Startseite ist die WordPress-Seite 42"), text);
        assertTrue(text.contains("Datumsformat „j. F Y“"), text);
        assertTrue(report.section(Step.MEDIA).counts().isEmpty());
        assertTrue(text.contains("Dieser Schritt ist noch nicht verfügbar."), text);
    }

    @Test
    @Order(3)
    void secondRunUpdatesOnlyUntouchedAccounts() throws Exception {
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
                "UPDATE wp_options SET option_value = 'posts' WHERE option_name = 'show_on_front'");
        // an admin deactivates multi before its first login
        inTx(() -> entityManager.createNativeQuery("UPDATE app_user SET active = false WHERE username = 'multi'")
                .executeUpdate());
        inTx(() -> entityManager.createNativeQuery("INSERT INTO security_event (type, user_id, details)"
                + " SELECT 'user_deactivated', id, '{}'::jsonb FROM app_user WHERE username = 'multi'").executeUpdate());
        Map<String, Long> before = counts();
        long leserVersion = user("leser").version;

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
    }

    @Test
    @Order(4)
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
    @Order(5)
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
                WordPressSource.READ_ONLY_PASSWORD, prefix, Optional.empty(), Optional.empty(), dryRun, false,
                steps, Path.of("target"));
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

package de.mwmrs.nexura.app.site;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import de.mwmrs.nexura.app.testing.Accounts;
import de.mwmrs.nexura.app.testing.Browser;
import de.mwmrs.nexura.app.testing.Fixtures;
import de.mwmrs.nexura.app.testing.Plugins;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.admin.MenuDetail;
import de.mwmrs.nexura.core.admin.MenuInput;
import de.mwmrs.nexura.core.admin.MenuManager;
import de.mwmrs.nexura.core.admin.TermManager;
import de.mwmrs.nexura.core.content.Content;
import de.mwmrs.nexura.core.content.ContentStatus;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.content.Visibility;
import de.mwmrs.nexura.core.editing.ContentEditor;
import de.mwmrs.nexura.core.term.Taxonomy;
import de.mwmrs.nexura.core.term.Term;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import de.mwmrs.nexura.core.theme.ThemeRegistry;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestSecurity;
import io.restassured.response.ValidatableResponse;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The render cache (SPEC §8.3) with the application: anonymous public pages and generated files
 * come from the cache, everything else never does, and changes through the services empty it.
 * Content is changed with SQL to see whether a response came from the cache.
 */
@QuarkusTest
@TestProfile(RenderCacheSiteTest.CacheOn.class)
@WithTestResource(PostgresTestResource.class)
class RenderCacheSiteTest {

    public static class CacheOn implements QuarkusTestProfile {

        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("nexura.site.cache.render.enabled", "true");
        }
    }

    private static final String NO_STORE = "private, no-store";

    @Inject
    Fixtures fixtures;

    @Inject
    Accounts accounts;

    @Inject
    EntityManager entityManager;

    @Inject
    ContentEditor editor;

    @Inject
    TermManager terms;

    @Inject
    MenuManager menus;

    @Inject
    ThemeRegistry themes;

    @Inject
    Plugins plugins;

    private long admin;

    @BeforeEach
    void admin() {
        if (admin == 0) {
            admin = fixtures.user("cache-admin-" + System.nanoTime(), Role.ADMIN);
        }
    }

    @Test
    void anonymousPublicPagesComeFromTheCache() {
        String path = "/" + page("cache-hit");
        String etag = get(path).statusCode(200).body(containsString("cache-hit")).extract().header("ETag");

        retitle("cache-hit", "Geänderter Titel");

        String again = get(path).statusCode(200)
                .header("Cache-Control", containsString("public"))
                .body(not(containsString("Geänderter Titel")))
                .extract().header("ETag");
        assertEquals(etag, again);
        given().redirects().follow(false).header("If-None-Match", etag).get(path).then().statusCode(304);
    }

    @Test
    void loadedEmbedsAreAVariantOfTheirOwn() {
        String path = "/" + page("cache-embed");
        QuarkusTransaction.requiringNew().run(() -> entityManager.createNativeQuery("UPDATE content SET body = "
                + "CAST('{\"type\":\"doc\",\"content\":[{\"type\":\"embed\",\"attrs\":{\"url\":"
                + "\"https://datawrapper.dwcdn.net/AbC12/3/\",\"height\":476}}]}' AS jsonb) WHERE slug = 'cache-embed'").executeUpdate());
        get(path).statusCode(200).body(not(containsString("<iframe")));
        get(path + "?embeds=1").statusCode(200).body(containsString("<iframe"))
                .body(containsString(" height=\"476\" "));
        get(path).statusCode(200).body(not(containsString("<iframe")))
                .body(containsString("data-nx-embed-height=\"476\""));
        get(path + "?embeds=1").statusCode(200).body(containsString("<iframe"));
    }

    @Test
    @TestSecurity(user = "admin")
    void signedInVisitorsNeverGetCachedPages() {
        String path = "/" + page("cache-signed-in");
        get(path).statusCode(200).header("Cache-Control", NO_STORE);

        retitle("cache-signed-in", "Frisch für Angemeldete");

        get(path).statusCode(200).header("Cache-Control", NO_STORE)
                .body(containsString("Frisch für Angemeldete"));
    }

    @Test
    void signedInRequestsDoNotFillTheCacheForGuests() {
        String path = "/" + page("cache-guest-after-member");
        String username = "cache-member-" + System.nanoTime();
        Browser member = accounts.signedIn(username, accounts.create(username, Role.MEMBER, true));
        assertEquals(NO_STORE, member.get(path).header("Cache-Control"));

        retitle("cache-guest-after-member", "Erster Gast-Abruf");

        get(path).statusCode(200).body(containsString("Erster Gast-Abruf"));
    }

    @Test
    void publishedCommentsEmptyTheCachePendingOnesDoNot() {
        plugins.settings("comments", "{\"minSeconds\": 0}");
        try {
            String slug = page("cache-comments");
            String path = "/" + slug;
            long id = contentId(slug);
            get(path).statusCode(200).body(not(containsString("Per SQL")));
            QuarkusTransaction.requiringNew().run(() -> entityManager.createNativeQuery(
                            "INSERT INTO plg_comments_comment (content_id, author_name, body, status)"
                                    + " VALUES (?1, 'Gast', 'Per SQL', 'approved')")
                    .setParameter(1, id).executeUpdate());

            String memberName = "cache-commenter-" + System.nanoTime();
            comment(accounts.signedIn(memberName, accounts.create(memberName, Role.MEMBER, true)), path, id, "Wartet");
            get(path).statusCode(200).body(not(containsString("Per SQL")));

            String editorName = "cache-editor-" + System.nanoTime();
            Browser editor = accounts.signedIn(editorName, accounts.create(editorName, Role.EDITOR, true));
            comment(editor, path, id, "Sofort");
            get(path).statusCode(200)
                    .body(containsString("Per SQL"))
                    .body(containsString("Sofort"))
                    .body(not(containsString("Wartet")));

            // Moderation: approving a pending comment empties the cache as well.
            long pending = ((Number) QuarkusTransaction.requiringNew().call(() -> entityManager.createNativeQuery(
                            "SELECT id FROM plg_comments_comment WHERE content_id = ?1 AND status = 'pending'")
                    .setParameter(1, id).getSingleResult())).longValue();
            assertEquals(200, editor.api("PUT", "/api/v1/plugins/comments/moderation/" + pending,
                    Map.of("status", "approved"), null).statusCode());
            get(path).statusCode(200).body(containsString("Wartet"));
        } finally {
            plugins.reset("comments");
        }
    }

    private static void comment(Browser browser, String path, long contentId, String text) {
        String html = browser.get(path).body().asString();
        java.util.regex.Matcher stamp = java.util.regex.Pattern.compile("name=\"stamp\" value=\"([^\"]*)\"")
                .matcher(html);
        if (!stamp.find()) {
            throw new AssertionError("no comment form: " + html);
        }
        assertEquals(303, browser.post("/api/v1/plugins/comments/comments", "content", Long.toString(contentId),
                "body", text, "stamp", stamp.group(1)).statusCode());
    }

    private long contentId(String slug) {
        return QuarkusTransaction.requiringNew().call(() -> ((Number) entityManager
                .createNativeQuery("SELECT id FROM content WHERE slug = ?1").setParameter(1, slug)
                .getSingleResult()).longValue());
    }

    @Test
    void notFoundIsNeverCached() {
        String slug = "cache-late-page";
        get("/" + slug).statusCode(404);

        fixtures.content(ContentType.PAGE, slug, Visibility.PUBLIC, admin, null, false, null);

        get("/" + slug).statusCode(200).body(containsString(slug));
    }

    @Test
    void searchIsNeverCached() {
        get("/search?q=quokkacache").statusCode(200).body(not(containsString("quokkacache-page")));

        fixtures.content(ContentType.PAGE, "quokkacache-page", Visibility.PUBLIC, admin, null, false, null);

        get("/search?q=quokkacache").statusCode(200).body(containsString("quokkacache-page"));
    }

    @Test
    void savingContentEmptiesTheCache() {
        String path = "/" + page("cache-content-change");
        get(path).statusCode(200);
        retitle("cache-content-change", "Nach dem Speichern");
        long other = fixtures.content(ContentType.PAGE, "cache-trashed", Visibility.PUBLIC, admin, null, false,
                null);

        editor.trash(adminViewer(), other, version(other));

        get(path).statusCode(200).body(containsString("Nach dem Speichern"));
        get("/cache-trashed").statusCode(404);
    }

    @Test
    void publishingScheduledContentEmptiesTheCache() {
        String path = "/" + page("cache-scheduler");
        get(path).statusCode(200);
        retitle("cache-scheduler", "Nach der Veröffentlichung");
        fixtures.content(ContentType.POST, "cache-scheduled-post", Visibility.PUBLIC, admin, null, false, null,
                ContentStatus.SCHEDULED, OffsetDateTime.now().minusMinutes(1));

        editor.publishDue();

        get(path).statusCode(200).body(containsString("Nach der Veröffentlichung"));
    }

    @Test
    void changingTermsEmptiesTheCache() {
        String path = "/" + page("cache-term-change");
        get(path).statusCode(200);
        retitle("cache-term-change", "Nach dem Begriff");
        long term = fixtures.term(Taxonomy.TAG, "cache-term");

        terms.delete(adminViewer(), term, entityManager.find(Term.class, term).version);

        get(path).statusCode(200).body(containsString("Nach dem Begriff"));
    }

    @Test
    void changingPluginsEmptiesTheCache() {
        String path = "/" + page("cache-plugin");
        get(path).statusCode(200);
        retitle("cache-plugin", "Nach Plugin-Änderung");
        get(path).statusCode(200).body(not(containsString("Nach Plugin-Änderung")));

        String username = "cache-plugin-admin-" + System.nanoTime();
        Browser admin = accounts.signedIn(username, accounts.create(username, Role.ADMIN, true));
        String version = admin.get("/api/v1/plugins/reading-time").header("ETag");
        assertEquals(200, admin.api("PUT", "/api/v1/plugins/reading-time",
                Map.of("enabled", true, "settings", Map.of("wordsPerMinute", 250)), version).statusCode());

        get(path).statusCode(200).body(containsString("Nach Plugin-Änderung"));
        String again = admin.get("/api/v1/plugins/reading-time").header("ETag");
        admin.api("PUT", "/api/v1/plugins/reading-time", Map.of("enabled", true, "settings", Map.of()), again);
    }

    @Test
    void changingMenusEmptiesTheCache() {
        String path = "/" + page("cache-menu-change");
        get(path).statusCode(200);
        retitle("cache-menu-change", "Nach dem Menü");

        MenuDetail menu = menus.create(adminViewer(), new MenuInput("Cache-Menü", null, List.of()));
        get(path).statusCode(200).body(containsString("Nach dem Menü"));

        retitle("cache-menu-change", "Nach dem Löschen des Menüs");
        menus.delete(adminViewer(), menu.id(), menu.version());
        get(path).statusCode(200).body(containsString("Nach dem Löschen des Menüs"));
    }

    @Test
    void activatingAThemeEmptiesTheCache() {
        String path = "/" + page("cache-theme");
        get(path).statusCode(200);
        retitle("cache-theme", "Nach dem Theme");

        themes.activate();

        get(path).statusCode(200).body(containsString("Nach dem Theme"));
    }

    @Test
    void changingThemeSettingsEmptiesTheCache() {
        String path = "/" + page("cache-theme-settings");
        get(path).statusCode(200);
        retitle("cache-theme-settings", "Nach den Theme-Einstellungen");
        get(path).statusCode(200).body(not(containsString("Nach den Theme-Einstellungen")));

        String username = "cache-theme-admin-" + System.nanoTime();
        Browser admin = accounts.signedIn(username, accounts.create(username, Role.ADMIN, true));
        String version = admin.get("/api/v1/themes/default").header("ETag");
        assertEquals(200, admin.api("PUT", "/api/v1/themes/default/settings",
                Map.of("settings", Map.of("showAuthorBox", false)), version).statusCode());
        get(path).statusCode(200).body(containsString("Nach den Theme-Einstellungen"));

        // Settings of a theme that is not active leave the cache alone.
        retitle("cache-theme-settings", "Unverändert im Cache");
        assertEquals(200, admin.api("PUT", "/api/v1/themes/plain/settings",
                Map.of("settings", Map.of("accent", "red")), "\"0\"").statusCode());
        get(path).statusCode(200).body(not(containsString("Unverändert im Cache")));

        QuarkusTransaction.requiringNew().run(() -> entityManager.createNativeQuery("DELETE FROM theme")
                .executeUpdate());
        themes.activate();
    }

    @Test
    void generatedFilesComeFromTheCacheForEveryone() {
        String etag = get("/feed").statusCode(200).extract().header("ETag");
        fixtures.content(ContentType.POST, "cache-feed-post", Visibility.PUBLIC, admin, null, false, null,
                ContentStatus.PUBLISHED, OffsetDateTime.now().minusMinutes(1));

        assertEquals(etag, get("/feed").statusCode(200).body(not(containsString("cache-feed-post")))
                .extract().header("ETag"));

        long other = fixtures.content(ContentType.PAGE, "cache-feed-trigger", Visibility.PUBLIC, admin, null, false,
                null);
        editor.trash(adminViewer(), other, version(other));

        assertNotEquals(etag, get("/feed").statusCode(200).body(containsString("cache-feed-post"))
                .extract().header("ETag"));
    }

    // Helpers

    /** A live public page; its address is {@code /slug}. */
    private String page(String slug) {
        fixtures.content(ContentType.PAGE, slug, Visibility.PUBLIC, admin, null, false, null);
        return slug;
    }

    /** Changes the title behind the application's back, as manual SQL would. */
    private void retitle(String slug, String title) {
        QuarkusTransaction.requiringNew().run(() -> entityManager
                .createNativeQuery("UPDATE content SET title = ?1 WHERE slug = ?2")
                .setParameter(1, title)
                .setParameter(2, slug)
                .executeUpdate());
    }

    private long version(long contentId) {
        return QuarkusTransaction.requiringNew().call(() -> entityManager.find(Content.class, contentId).version);
    }

    private Viewer adminViewer() {
        return new Viewer(admin, Role.ADMIN, "cache-admin", Set.of());
    }

    private static ValidatableResponse get(String path) {
        return given().redirects().follow(false).get(path).then();
    }
}

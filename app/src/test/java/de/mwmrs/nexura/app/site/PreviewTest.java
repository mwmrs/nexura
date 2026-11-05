package de.mwmrs.nexura.app.site;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.app.testing.Accounts;
import de.mwmrs.nexura.app.testing.Browser;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.content.Content;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** {@code /preview/{token}} and {@code POST /api/v1/contents/{id}/preview-token} (SPEC §8.1, §14, §15). */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class PreviewTest {

    private static final String P = "prev-";
    private static final String CONTENTS = "/api/v1/contents";

    @Inject
    Accounts accounts;

    @Inject
    EntityManager entityManager;

    private static Map<String, Long> ids;
    private static Map<String, Browser> browsers;

    @BeforeEach
    void signIn() {
        if (browsers != null) {
            return;
        }
        ids = new HashMap<>();
        browsers = new HashMap<>();
        for (var entry : Map.of("editor", Role.EDITOR, "author", Role.AUTHOR, "author2", Role.AUTHOR).entrySet()) {
            String username = P + entry.getKey();
            long id = accounts.create(username, entry.getValue(), true);
            ids.put(entry.getKey(), id);
            browsers.put(entry.getKey(), accounts.signedIn(username, id));
        }
    }

    @Test
    void showsTheAutosaveWithoutChangingTheStoredContent() {
        long id = create("author", Map.of("type", "post", "title", P + "Gespeichert", "slug", P + "entwurf",
                "excerpt", "Gespeicherter Auszug"));
        String url = previewUrl("author", id);

        ExtractableResponse<Response> stored = as("author").get(url);
        assertEquals(200, stored.statusCode());
        assertTrue(stored.body().asString().contains(P + "Gespeichert"));
        assertTrue(stored.body().asString().contains("class=\"site-preview\""));
        assertFalse(stored.body().asString().contains("Lesezeit"));

        Map<String, Object> autosave = Map.of("title", P + "Zwischenstand", "excerpt", "Neuer Auszug",
                "body", Map.of("type", "doc", "content", List.of(Map.of("type", "paragraph",
                        "content", List.of(Map.of("type", "text", "text", "Text aus dem Autosave"))))));
        assertEquals(200, as("author").api("PUT", CONTENTS + "/" + id + "/autosave", autosave, null).statusCode());

        // The same token can be reloaded and shows the newer state.
        String html = as("author").get(url).body().asString();
        assertTrue(html.contains(P + "Zwischenstand"));
        assertTrue(html.contains("Text aus dem Autosave"));
        // Plugin data is computed from the autosave, too (SPEC §12).
        assertTrue(html.contains("1 Min. Lesezeit"));
        assertFalse(html.contains(P + "Gespeichert"));
        assertEquals(P + "Gespeichert", as("author").get(CONTENTS + "/" + id).jsonPath().getString("title"));
        assertEquals("draft", as("author").get(CONTENTS + "/" + id).jsonPath().getString("status"));

        // Autosaves are per user: the editor's preview shows the stored state.
        String editorHtml = as("editor").get(previewUrl("editor", id)).body().asString();
        assertTrue(editorHtml.contains(P + "Gespeichert"));
        assertFalse(editorHtml.contains(P + "Zwischenstand"));
    }

    @Test
    void isNeverCachedIndexedOrReferred() {
        long id = create("author", Map.of("type", "page", "title", P + "Seite", "status", "published"));
        ExtractableResponse<Response> response = as("author").get(previewUrl("author", id));
        assertEquals(200, response.statusCode());
        assertEquals("private, no-store", response.header("Cache-Control"));
        assertEquals("no-referrer", response.header("Referrer-Policy"));
        assertEquals("noindex, nofollow", response.header("X-Robots-Tag"));
        assertNotNull(response.header("Content-Security-Policy"));
        assertTrue(response.body().asString().contains("<meta name=\"robots\" content=\"noindex\">"));
        // Everywhere else the default policy still applies.
        assertEquals("strict-origin-when-cross-origin", as("author").get("/").header("Referrer-Policy"));
    }

    @Test
    void worksOnlyInTheSessionOfItsUser() {
        long id = create("author", Map.of("type", "post", "title", P + "Gebunden"));
        String url = previewUrl("author", id);
        assertEquals(200, as("author").get(url).statusCode());
        // The editor may edit the post, the other author may not; neither can use the token.
        assertEquals(404, as("editor").get(url).statusCode());
        assertEquals(404, as("author2").get(url).statusCode());
        ExtractableResponse<Response> guest = given().redirects().follow(false).get(url).then().extract();
        assertEquals(404, guest.statusCode());
        assertEquals("private, no-store", guest.header("Cache-Control"));
        assertEquals("no-referrer", guest.header("Referrer-Policy"));
        assertEquals(404, as("author").get("/preview/" + "a".repeat(43)).statusCode());
        assertEquals(404, as("author").get("/preview/kein-token").statusCode());
    }

    @Test
    void endsWhenTheTokenExpiresOrIsReplaced() {
        long first = create("author2", Map.of("type", "post", "title", P + "Erster"));
        long second = create("author2", Map.of("type", "post", "title", P + "Zweiter"));
        String old = previewUrl("author2", first);
        String other = previewUrl("author2", second);
        String renewed = previewUrl("author2", first);
        // A new token replaces the open one for the same content only.
        assertEquals(404, as("author2").get(old).statusCode());
        assertEquals(200, as("author2").get(renewed).statusCode());
        assertEquals(200, as("author2").get(other).statusCode());

        accounts.expireTokens(ids.get("author2"));
        assertEquals(404, as("author2").get(renewed).statusCode());
        assertEquals(404, as("author2").get(other).statusCode());
    }

    @Test
    void endsWhenTheRightToEditIsWithdrawn() {
        long id = create("editor", Map.of("type", "post", "title", P + "Geteilt", "visibility", "restricted"));
        long author2 = ids.get("author2");
        ExtractableResponse<Response> acl = as("editor").api("PUT", CONTENTS + "/" + id + "/acl",
                List.of(Map.of("principalType", "user", "principalId", author2, "permission", "write")), "\"0\"");
        assertEquals(200, acl.statusCode());
        String url = previewUrl("author2", id);
        assertEquals(200, as("author2").get(url).statusCode());

        assertEquals(200, as("editor").api("PUT", CONTENTS + "/" + id + "/acl",
                List.of(Map.of("principalType", "user", "principalId", author2, "permission", "read")),
                acl.header("ETag")).statusCode());
        assertEquals(404, as("author2").get(url).statusCode());
    }

    @Test
    void needsTheRightToEdit() {
        long id = create("author", Map.of("type", "post", "title", P + "Fremd"));
        // Not visible to the other author at all, so it does not exist for them.
        assertEquals(404, as("author2").api("POST", CONTENTS + "/" + id + "/preview-token", null, null).statusCode());
        long published = create("author", Map.of("type", "post", "title", P + "Lesbar", "status", "published"));
        assertEquals(403, as("author2").api("POST", CONTENTS + "/" + published + "/preview-token", null, null)
                .statusCode());
        // State-changing: without the CSRF header the API refuses.
        assertEquals(403, given().cookie(Browser.SESSION, as("author").cookie(Browser.SESSION))
                .post(CONTENTS + "/" + id + "/preview-token").statusCode());
    }

    /** Unpublished posts have no date yet; the date permalink then uses the current time. */
    @Test
    void rendersADraftUnderTheDatePermalink() {
        long id = create("author", Map.of("type", "post", "title", P + "Ohne Datum"));
        QuarkusTransaction.requiringNew().run(() ->
                assertEquals(null, entityManager.find(Content.class, id).publishedAt));
        String html = as("author").get(previewUrl("author", id)).body().asString();
        OffsetDateTime now = OffsetDateTime.now();
        assertTrue(html.contains(P + "Ohne Datum"));
        assertTrue(html.contains("/%04d/%02d/%sohne-datum".formatted(now.getYear(), now.getMonthValue(), P)), html);
    }

    private String previewUrl(String user, long id) {
        ExtractableResponse<Response> response = as(user).api("POST", CONTENTS + "/" + id + "/preview-token", null,
                null);
        assertEquals(200, response.statusCode(), response.body().asString());
        assertEquals("private, no-store", response.header("Cache-Control"));
        assertTrue(OffsetDateTime.parse(response.jsonPath().getString("expiresAt")).isAfter(OffsetDateTime.now()));
        String url = response.jsonPath().getString("url");
        assertTrue(url.matches("/preview/[A-Za-z0-9_-]{43}"), url);
        return url;
    }

    private static Browser as(String user) {
        return browsers.get(user);
    }

    private static long create(String user, Map<String, Object> input) {
        ExtractableResponse<Response> created = as(user).api("POST", CONTENTS, input, null);
        assertEquals(201, created.statusCode(), created.body().asString());
        return created.jsonPath().getLong("id");
    }
}

package de.mwmrs.nexura.app.api;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.app.testing.Accounts;
import de.mwmrs.nexura.app.testing.Browser;
import de.mwmrs.nexura.app.testing.Fixtures;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.editing.ContentEditor;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** {@code /api/v1/contents}: editing posts and pages through the API (SPEC §5.4, §6, §14). */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class ContentApiTest {

    private static final String P = "capi-";
    private static final String CONTENTS = "/api/v1/contents";

    @Inject
    Accounts accounts;

    @Inject
    Fixtures fixtures;

    @Inject
    ContentEditor editor;

    private static Map<String, Long> ids;
    private static Map<String, Browser> browsers;

    @BeforeEach
    void signIn() {
        if (browsers != null) {
            return;
        }
        ids = new HashMap<>();
        browsers = new HashMap<>();
        for (var entry : Map.of("admin", Role.ADMIN, "editor", Role.EDITOR, "author", Role.AUTHOR,
                "author2", Role.AUTHOR, "contributor", Role.CONTRIBUTOR).entrySet()) {
            String username = P + entry.getKey();
            long id = accounts.create(username, entry.getValue(), true);
            ids.put(entry.getKey(), id);
            Browser browser = new Browser();
            browser.login(username, Accounts.PASSWORD, "/admin/");
            browser.get("/login/2fa");
            browser.post("/login/2fa", "code", accounts.code(id), "next", "/admin/");
            assertEquals(200, browser.get("/api/v1/auth/me").statusCode(), username);
            browsers.put(entry.getKey(), browser);
        }
    }

    @Test
    void createReadAndUpdateWithOptimisticLocking() {
        ExtractableResponse<Response> created = as("author").api("POST", CONTENTS,
                Map.of("type", "post", "title", "Über uns & mehr"), null);
        assertEquals(201, created.statusCode());
        long id = created.jsonPath().getLong("id");
        assertTrue(created.header("Location").endsWith(CONTENTS + "/" + id));
        assertEquals("\"0\"", created.header("ETag"));
        assertEquals("ueber-uns-mehr", created.jsonPath().getString("slug"));
        assertEquals("draft", created.jsonPath().getString("status"));
        assertEquals("members", created.jsonPath().getString("visibility"));
        assertTrue(created.jsonPath().getBoolean("permissions.write"));
        assertTrue(created.jsonPath().getBoolean("permissions.manageAccess"));

        ExtractableResponse<Response> read = as("author").get(CONTENTS + "/" + id);
        assertEquals(200, read.statusCode());
        assertEquals("private, no-store", read.header("Cache-Control"));
        assertEquals("\"0\"", read.header("ETag"));

        Map<String, Object> change = Map.of("type", "post", "title", "Neu");
        assertEquals(428, as("author").api("PUT", CONTENTS + "/" + id, change, null).statusCode());
        assertEquals(409, as("author").api("PUT", CONTENTS + "/" + id, change, "\"7\"").statusCode());
        assertEquals(409, as("author").api("PUT", CONTENTS + "/" + id, change, "*").statusCode());

        ExtractableResponse<Response> updated = as("author").api("PUT", CONTENTS + "/" + id, change, "\"0\"");
        assertEquals(200, updated.statusCode());
        assertEquals("Neu", updated.jsonPath().getString("title"));
        assertEquals("ueber-uns-mehr", updated.jsonPath().getString("slug"));
        assertEquals("\"1\"", updated.header("ETag"));
        // A second save with the old version is a conflict (SPEC §5.4).
        assertEquals(409, as("author").api("PUT", CONTENTS + "/" + id, change, "\"0\"").statusCode());
    }

    /** The permalink contains the date: saving published content must not move it (SPEC §8.1). */
    @Test
    void updatesKeepThePublicationTime() {
        ExtractableResponse<Response> published = create("author", Map.of("type", "post", "title", "Datiert",
                "slug", P + "datiert", "status", "published", "publishedAt", "2001-02-03T12:00:00Z"));
        assertEquals("published", published.jsonPath().getString("status"));
        long id = published.jsonPath().getLong("id");
        ExtractableResponse<Response> updated = as("author").api("PUT", CONTENTS + "/" + id,
                Map.of("type", "post", "title", "Datiert, geändert"), "\"0\"");
        assertEquals(200, updated.statusCode());
        assertEquals(published.jsonPath().getString("publishedAt"), updated.jsonPath().getString("publishedAt"));
        assertEquals(200, given().get("/2001/02/" + P + "datiert").statusCode());
    }

    /** SPEC §5.2: only posts have a format; like the layout it is cleared when an update omits it. */
    @Test
    void postsHaveAFormatFromTheFixedList() {
        ExtractableResponse<Response> created = create("author", Map.of("type", "post", "title", "Eingeordnet",
                "format", "fact-check"));
        assertEquals(201, created.statusCode());
        assertEquals("fact-check", created.jsonPath().getString("format"));
        long id = created.jsonPath().getLong("id");
        assertEquals("fact-check", as("author").get(CONTENTS + "/" + id).jsonPath().getString("format"));

        ExtractableResponse<Response> changed = as("author").api("PUT", CONTENTS + "/" + id,
                Map.of("type", "post", "title", "Eingeordnet", "format", "breaking"), "\"0\"");
        assertEquals("breaking", changed.jsonPath().getString("format"));
        ExtractableResponse<Response> cleared = as("author").api("PUT", CONTENTS + "/" + id,
                Map.of("type", "post", "title", "Eingeordnet"), "\"1\"");
        assertEquals(200, cleared.statusCode());
        assertNull(cleared.jsonPath().getString("format"));

        assertEquals(400, create("author", Map.of("type", "post", "title", "x", "format", "gossip")).statusCode());
        ExtractableResponse<Response> page = create("author", Map.of("type", "page", "title", "x",
                "format", "analysis"));
        assertEquals(422, page.statusCode());
        assertEquals("format", page.jsonPath().getString("errors[0].field"));
    }

    /** Moving a page could end inheritance and expose it; the client has to say so explicitly. */
    @Test
    void movingAPageRequiresAnExplicitInheritanceChoice() {
        long parent = create("author", Map.of("type", "page", "title", P + "bereich", "visibility", "restricted"))
                .jsonPath().getLong("id");
        ExtractableResponse<Response> child = create("author", Map.of("type", "page", "title", "Unterseite",
                "parentId", parent));
        assertTrue(child.jsonPath().getBoolean("aclInherit"));
        long id = child.jsonPath().getLong("id");

        ExtractableResponse<Response> moved = as("author").api("PUT", CONTENTS + "/" + id,
                Map.of("type", "page", "title", "Unterseite"), "\"0\"");
        assertEquals(422, moved.statusCode());
        assertEquals("aclInherit", moved.jsonPath().getString("errors[0].field"));
        ExtractableResponse<Response> kept = as("author").api("PUT", CONTENTS + "/" + id,
                Map.of("type", "page", "title", "Unterseite", "parentId", parent), "\"0\"");
        assertEquals(200, kept.statusCode());
        assertTrue(kept.jsonPath().getBoolean("aclInherit"));
        ExtractableResponse<Response> detached = as("author").api("PUT", CONTENTS + "/" + id,
                Map.of("type", "page", "title", "Unterseite", "aclInherit", false), kept.header("ETag"));
        assertEquals(200, detached.statusCode());
        assertFalse(detached.jsonPath().getBoolean("aclInherit"));
    }

    @Test
    void stateChangesNeedTheCsrfHeader() {
        long id = create("author", Map.of("type", "post", "title", "Ohne Token")).jsonPath().getLong("id");
        assertEquals(204, as("author").api("DELETE", CONTENTS + "/" + id, null, "\"0\"").statusCode());
        ExtractableResponse<Response> response = as("author").post(given().header("If-Match", "\"1\""),
                CONTENTS + "/" + id + "/restore");
        assertEquals(403, response.statusCode());
        assertEquals("application/problem+json", response.contentType());
    }

    @Test
    void invalidInputIsRejectedWithFieldErrors() {
        ExtractableResponse<Response> badDocument = as("author").api("POST", CONTENTS, Map.of("type", "post",
                "title", "Kaputt", "body", Map.of("type", "doc", "content", List.of(Map.of("type", "script")))), null);
        assertEquals(422, badDocument.statusCode());
        assertEquals("application/problem+json", badDocument.contentType());
        assertEquals("body", badDocument.jsonPath().getString("errors[0].field"));

        assertEquals(422, create("author", Map.of("type", "post", "title", "x", "slug", "Nicht Gültig")).statusCode());
        assertEquals(422, create("author", Map.of("type", "page", "title", "x", "slug", "admin")).statusCode());
        assertEquals(422, create("author", Map.of("type", "post", "title", " ")).statusCode());
        assertEquals(422, create("author", Map.of("type", "post", "title", "x", "parentId", 1)).statusCode());
        assertEquals(422, create("author", Map.of("type", "post", "title", "x", "status", "scheduled")).statusCode());
        assertEquals(422, create("author", Map.of("type", "post", "title", "x", "termIds", List.of(999_999)))
                .statusCode());
        assertEquals(422, create("author", Map.of("type", "post", "title", "x",
                "seo", Map.of("canonical", "javascript:alert(1)"))).statusCode());
        assertEquals(422, create("author", Map.of("title", "ohne Typ")).statusCode());

        assertEquals(201, create("author", Map.of("type", "post", "title", "x", "slug", P + "taken")).statusCode());
        ExtractableResponse<Response> taken = create("author2", Map.of("type", "post", "title", "x", "slug", P + "taken"));
        assertEquals(422, taken.statusCode());
        assertEquals("slug", taken.jsonPath().getString("errors[0].field"));
        // Derived slugs are made unique instead.
        assertEquals(P + "taken-2", create("author", Map.of("type", "post", "title", P + "taken")).jsonPath()
                .getString("slug"));
        // A derived page slug avoids reserved system paths.
        assertEquals("admin-2", create("author", Map.of("type", "page", "title", "Admin")).jsonPath()
                .getString("slug"));
    }

    /** SPEC §7.2: absolute addresses of the own site (base-url https://nexura.test) are stored as paths. */
    @Test
    void ownAbsoluteUrlsAreStoredAsPaths() {
        Map<String, Object> link = Map.of("type", "link", "attrs", Map.of("href", "https://NEXURA.test/ueber-uns?a=1#b"));
        Map<String, Object> body = Map.of("type", "doc", "content", List.of(
                Map.of("type", "paragraph", "content", List.of(
                        Map.of("type", "text", "text", "eigen", "marks", List.of(link)),
                        Map.of("type", "text", "text", "fremd", "marks", List.of(Map.of("type", "link",
                                "attrs", Map.of("href", "https://example.org/x")))))),
                Map.of("type", "button", "attrs", Map.of("text", "Los", "url", "http://nexura.test"))));
        ExtractableResponse<Response> created = create("author", Map.of("type", "post", "title", P + "eigene Links",
                "body", body, "seo", Map.of("canonical", "https://nexura.test/2026/01/kanonisch")));
        assertEquals(201, created.statusCode(), created.body().asString());
        assertEquals("/ueber-uns?a=1#b", created.jsonPath().getString("body.content[0].content[0].marks[0].attrs.href"));
        assertEquals("https://example.org/x",
                created.jsonPath().getString("body.content[0].content[1].marks[0].attrs.href"));
        assertEquals("/", created.jsonPath().getString("body.content[1].attrs.url"));
        assertEquals("/2026/01/kanonisch", created.jsonPath().getString("seo.canonical"));
    }

    @Test
    void onlyAdminsMayStoreTheHtmlBlock() {
        Map<String, Object> input = Map.of("type", "post", "title", "Roh", "body", Map.of("type", "doc",
                "content", List.of(Map.of("type", "html", "attrs", Map.of("html", "<p>x</p>")))));
        assertEquals(422, create("editor", input).statusCode());
        assertEquals(201, create("admin", input).statusCode());
    }

    @Test
    void contributorsSubmitForReviewButCannotPublish() {
        assertEquals(403, create("contributor", Map.of("type", "post", "title", "Sofort", "status", "published"))
                .statusCode());
        ExtractableResponse<Response> pending = create("contributor",
                Map.of("type", "post", "title", "Zur Prüfung", "status", "pending"));
        assertEquals(201, pending.statusCode());
        assertFalse(pending.jsonPath().getBoolean("permissions.publish"));
        long id = pending.jsonPath().getLong("id");

        ExtractableResponse<Response> published = as("editor").api("PUT", CONTENTS + "/" + id,
                Map.of("type", "post", "title", "Zur Prüfung", "status", "published"), "\"0\"");
        assertEquals(200, published.statusCode());
        assertEquals("published", published.jsonPath().getString("status"));
        assertNotNull(published.jsonPath().getString("publishedAt"));

        // Once published, the contributor still sees it but can no longer change or delete it.
        ExtractableResponse<Response> read = as("contributor").get(CONTENTS + "/" + id);
        assertEquals(200, read.statusCode());
        assertFalse(read.jsonPath().getBoolean("permissions.write"));
        assertEquals(403, as("contributor").api("PUT", CONTENTS + "/" + id,
                Map.of("type", "post", "title", "Geändert", "status", "pending"), "\"1\"").statusCode());
        assertEquals(403, as("contributor").api("DELETE", CONTENTS + "/" + id, null, "\"1\"").statusCode());
    }

    @Test
    void onlyAdminsAndOwnersChangeAccess() {
        long id = create("author", Map.of("type", "post", "title", "Offen")).jsonPath().getLong("id");

        ExtractableResponse<Response> edited = as("editor").api("PUT", CONTENTS + "/" + id,
                Map.of("type", "post", "title", "Vom Redakteur"), "\"0\"");
        assertEquals(200, edited.statusCode());
        assertFalse(edited.jsonPath().getBoolean("permissions.manageAccess"));
        assertEquals(403, as("editor").api("PUT", CONTENTS + "/" + id,
                Map.of("type", "post", "title", "x", "visibility", "restricted"), "\"1\"").statusCode());
        assertEquals(403, as("editor").api("PUT", CONTENTS + "/" + id + "/acl", List.of(), "\"1\"").statusCode());

        long aclEvents = accounts.events(ids.get("author"), "content_acl_changed");
        long accessEvents = accounts.events(ids.get("author"), "content_access_changed");
        long member = accounts.create(P + "acl-member", Role.MEMBER, false);
        long group = fixtures.group(P + "acl-group", member);
        ExtractableResponse<Response> acl = as("author").api("PUT", CONTENTS + "/" + id + "/acl", List.of(
                Map.of("principalType", "group", "principalId", group, "permission", "write"),
                Map.of("principalType", "user", "principalId", ids.get("author2"), "permission", "delete")), "\"1\"");
        assertEquals(200, acl.statusCode());
        assertEquals("\"2\"", acl.header("ETag"));
        assertEquals(aclEvents + 1, accounts.events(ids.get("author"), "content_acl_changed"));
        assertEquals(List.of(P + "acl-group", P + "author2"), as("author").get(CONTENTS + "/" + id + "/acl")
                .jsonPath().getList("name"));

        // The ACL now lets author2 delete, but not pass on rights.
        ExtractableResponse<Response> forAuthor2 = as("author2").get(CONTENTS + "/" + id);
        assertTrue(forAuthor2.jsonPath().getBoolean("permissions.delete"));
        assertFalse(forAuthor2.jsonPath().getBoolean("permissions.manageAccess"));
        assertEquals(403, as("author2").api("PUT", CONTENTS + "/" + id + "/acl", List.of(), "\"2\"").statusCode());

        ExtractableResponse<Response> restricted = as("author").api("PUT", CONTENTS + "/" + id,
                Map.of("type", "post", "title", "x", "visibility", "restricted"), "\"2\"");
        assertEquals(200, restricted.statusCode());
        assertEquals(accessEvents + 1, accounts.events(ids.get("author"), "content_access_changed"));
    }

    @Test
    void membersOnlyGetReadAccess() {
        long id = create("author", Map.of("type", "post", "title", "Für Mitglieder")).jsonPath().getLong("id");
        long member = accounts.create(P + "reader", Role.MEMBER, false);
        ExtractableResponse<Response> write = as("author").api("PUT", CONTENTS + "/" + id + "/acl",
                List.of(Map.of("principalType", "user", "principalId", member, "permission", "write")), "\"0\"");
        assertEquals(422, write.statusCode());
        assertEquals("entries[0]", write.jsonPath().getString("errors[0].field"));
        assertEquals(422, as("author").api("PUT", CONTENTS + "/" + id + "/acl",
                List.of(Map.of("principalType", "group", "principalId", 999_999, "permission", "read")), "\"0\"")
                .statusCode());
        assertEquals(200, as("author").api("PUT", CONTENTS + "/" + id + "/acl",
                List.of(Map.of("principalType", "user", "principalId", member, "permission", "read")), "\"0\"")
                .statusCode());
    }

    @Test
    void restrictedContentLooksMissing() {
        long id = create("author", Map.of("type", "post", "title", "Geheim", "visibility", "restricted"))
                .jsonPath().getLong("id");
        assertEquals(404, as("editor").get(CONTENTS + "/" + id).statusCode());
        assertEquals(404, as("author2").api("PUT", CONTENTS + "/" + id,
                Map.of("type", "post", "title", "x"), "\"0\"").statusCode());
        assertFalse(as("editor").get(CONTENTS + "?size=100&q=geheim").jsonPath().getList("items.id", Long.class)
                .contains(id));
        assertEquals(200, as("admin").get(CONTENTS + "/" + id).statusCode());

        // Drafts of others are hidden as well, unless the viewer may edit them.
        long draft = create("author", Map.of("type", "post", "title", "Entwurf")).jsonPath().getLong("id");
        assertEquals(404, as("author2").get(CONTENTS + "/" + draft).statusCode());
        assertEquals(200, as("editor").get(CONTENTS + "/" + draft).statusCode());
    }

    @Test
    void trashRestoreAndPermanentDeletion() {
        long deletions = accounts.events(ids.get("admin"), "content_deleted");
        long id = create("author", Map.of("type", "post", "title", "Wegwerfen")).jsonPath().getLong("id");
        assertEquals(204, as("author").api("DELETE", CONTENTS + "/" + id, null, "\"0\"").statusCode());
        assertEquals("trash", as("author").get(CONTENTS + "/" + id).jsonPath().getString("status"));
        assertFalse(listIds("author", "").contains(id));
        assertTrue(listIds("author", "&status=trash").contains(id));

        ExtractableResponse<Response> restored = as("author").api("POST", CONTENTS + "/" + id + "/restore", null, "\"1\"");
        assertEquals(200, restored.statusCode());
        assertEquals("draft", restored.jsonPath().getString("status"));

        assertEquals(422, as("admin").api("DELETE", CONTENTS + "/" + id + "?permanent=true", null, "\"2\"")
                .statusCode());
        assertEquals(204, as("author").api("DELETE", CONTENTS + "/" + id, null, "\"2\"").statusCode());
        assertEquals(403, as("author").api("DELETE", CONTENTS + "/" + id + "?permanent=true", null, "\"3\"")
                .statusCode());
        assertEquals(204, as("admin").api("DELETE", CONTENTS + "/" + id + "?permanent=true", null, "\"3\"")
                .statusCode());
        assertEquals(404, as("admin").get(CONTENTS + "/" + id).statusCode());
        assertEquals(deletions + 1, accounts.events(ids.get("admin"), "content_deleted"));
    }

    @Test
    void savingDiscardsTheAutosave() {
        long id = create("author", Map.of("type", "post", "title", "Mit Autosave")).jsonPath().getLong("id");
        String autosave = CONTENTS + "/" + id + "/autosave";
        assertEquals(204, as("author").get(autosave).statusCode());
        assertEquals(200, as("author").api("PUT", autosave, Map.of("title", "Zwischenstand"), null).statusCode());
        assertEquals("Zwischenstand", as("author").get(autosave).jsonPath().getString("title"));
        // Autosaves are per user.
        assertEquals(204, as("editor").get(autosave).statusCode());

        assertEquals(200, as("author").api("PUT", CONTENTS + "/" + id,
                Map.of("type", "post", "title", "Gespeichert"), "\"0\"").statusCode());
        assertEquals(204, as("author").get(autosave).statusCode());
    }

    @Test
    void listIsPagedAndValidated() {
        for (int i = 1; i <= 3; i++) {
            create("author2", Map.of("type", "post", "title", P + "liste " + i));
        }
        ExtractableResponse<Response> page = as("author2").get(CONTENTS + "?q=" + P + "liste&size=2&sort=title&dir=asc");
        assertEquals(200, page.statusCode());
        assertEquals(3, page.jsonPath().getInt("total"));
        assertEquals(List.of(P + "liste 1", P + "liste 2"), page.jsonPath().getList("items.title"));
        assertEquals(List.of(P + "liste 3"), as("author2").get(CONTENTS + "?q=" + P + "liste&size=2&page=2&sort=title&dir=asc")
                .jsonPath().getList("items.title"));
        // Wildcards in the search are literal: an unescaped "_" would match all three.
        assertEquals(0, as("author2").get(CONTENTS + "?q=" + P + "liste_").jsonPath().getInt("total"));

        assertEquals(422, as("author2").get(CONTENTS + "?size=0").statusCode());
        assertEquals(422, as("author2").get(CONTENTS + "?size=101").statusCode());
        assertEquals(422, as("author2").get(CONTENTS + "?sort=password").statusCode());
        assertEquals(422, as("author2").get(CONTENTS + "?status=gone").statusCode());
    }

    @Test
    void membersHaveNoApiAccessToContent() {
        accounts.create(P + "member", Role.MEMBER, false);
        Browser member = new Browser();
        member.login(P + "member", Accounts.PASSWORD, null);
        assertEquals(403, member.get(CONTENTS).statusCode());
        assertEquals(401, new Browser().get(CONTENTS).statusCode());
    }

    /**
     * Acceptance of M3 on the API side: a post shared with one group and scheduled appears on
     * time, and only for that group.
     */
    @Test
    void scheduledPostAppearsOnTimeOnlyForTheGroup() {
        long insider = accounts.create(P + "insider", Role.MEMBER, false);
        accounts.create(P + "outsider", Role.MEMBER, false);
        long group = fixtures.group(P + "insiders", insider);

        ExtractableResponse<Response> created = create("author", Map.of("type", "post", "title", "Termine",
                "slug", P + "termine", "visibility", "restricted", "status", "published",
                "publishedAt", OffsetDateTime.now().plusHours(1).toString()));
        assertEquals("scheduled", created.jsonPath().getString("status"));
        long id = created.jsonPath().getLong("id");
        assertEquals(200, as("author").api("PUT", CONTENTS + "/" + id + "/acl",
                List.of(Map.of("principalType", "group", "principalId", group, "permission", "read")), "\"0\"")
                .statusCode());

        Browser insiderBrowser = new Browser();
        insiderBrowser.login(P + "insider", Accounts.PASSWORD, null);
        Browser outsiderBrowser = new Browser();
        outsiderBrowser.login(P + "outsider", Accounts.PASSWORD, null);
        String url = "/2001/02/" + P + "termine";

        fixtures.publishedAt(id, OffsetDateTime.parse("2001-02-03T12:00:00Z"));
        // Not yet published by the scheduler: not live for anybody.
        assertEquals(404, insiderBrowser.get(url).statusCode());

        assertTrue(editor.publishDue() >= 1);
        assertEquals("published", as("author").get(CONTENTS + "/" + id).jsonPath().getString("status"));
        assertEquals(200, insiderBrowser.get(url).statusCode());
        assertEquals(404, outsiderBrowser.get(url).statusCode());
        assertEquals(404, given().redirects().follow(false).get(url).statusCode());
    }

    private static Browser as(String user) {
        return browsers.get(user);
    }

    private static ExtractableResponse<Response> create(String user, Map<String, Object> input) {
        return as(user).api("POST", CONTENTS, input, null);
    }

    private static List<Long> listIds(String user, String query) {
        return as(user).get(CONTENTS + "?size=100" + query).jsonPath().getList("items.id", Long.class);
    }
}

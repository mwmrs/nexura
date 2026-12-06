package de.mwmrs.nexura.app.api;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.app.testing.Accounts;
import de.mwmrs.nexura.app.testing.Browser;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.path.json.JsonPath;
import jakarta.inject.Inject;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** {@code /api/v1/overview} (SPEC §15): counted like the admin lists, parts by role. */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class OverviewApiTest {

    private static final String P = "ovapi-";
    private static final String OVERVIEW = "/api/v1/overview";
    private static final List<String> STAFF = List.of("admin", "editor", "author", "contributor");
    private static final List<String> STATUSES = List.of("published", "scheduled", "pending", "draft", "trash");

    @Inject
    Accounts accounts;

    private static Map<String, Browser> browsers;

    @BeforeEach
    void signIn() {
        if (browsers != null) {
            return;
        }
        browsers = new HashMap<>();
        for (var entry : Map.of("admin", Role.ADMIN, "editor", Role.EDITOR, "author", Role.AUTHOR,
                "contributor", Role.CONTRIBUTOR, "member", Role.MEMBER).entrySet()) {
            long id = accounts.create(P + entry.getKey(), entry.getValue(), true);
            browsers.put(entry.getKey(), accounts.signedIn(P + entry.getKey(), id));
        }
    }

    @Test
    void contentIsCountedLikeTheContentList() {
        // Content the others cannot see: a restricted draft of the admin, a draft of the author.
        assertEquals(201, browsers.get("admin").api("POST", "/api/v1/contents",
                Map.of("type", "post", "title", P + "geheim", "visibility", "restricted"), null).statusCode());
        assertEquals(201, browsers.get("author").api("POST", "/api/v1/contents",
                Map.of("type", "page", "title", P + "entwurf"), null).statusCode());

        for (String user : STAFF) {
            JsonPath overview = overview(user);
            for (String type : List.of("post", "page")) {
                for (String status : STATUSES) {
                    long listed = browsers.get(user).get("/api/v1/contents?size=1&type=" + type + "&status=" + status)
                            .jsonPath().getLong("total");
                    assertEquals(listed, overview.getLong(type + "s." + status), user + " " + type + " " + status);
                }
            }
        }
        long adminDrafts = overview("admin").getLong("posts.draft");
        long editorDrafts = overview("editor").getLong("posts.draft");
        assertTrue(adminDrafts > editorDrafts, "the restricted draft is not counted for the editor");
        assertTrue(overview("contributor").getLong("pages.draft") < overview("author").getLong("pages.draft"),
                "another author's draft is not counted for the contributor");
    }

    @Test
    void mediaAreCountedLikeTheLibrary() {
        for (String user : STAFF) {
            JsonPath overview = overview(user);
            for (String kind : List.of("image", "audio", "video", "pdf")) {
                long listed = browsers.get(user).get("/api/v1/media?size=1&kind=" + kind).jsonPath().getLong("total");
                assertEquals(listed, overview.getLong("media." + kind), user + " " + kind);
            }
        }
        for (String user : List.of("admin", "editor")) {
            JsonPath overview = overview(user);
            assertNotNull(overview.get("media.bytes"), user);
            assertEquals(browsers.get(user).get("/api/v1/media?size=1&kind=image&altMissing=true").jsonPath()
                    .getLong("total"), overview.getLong("media.missingAlt"), user);
        }
        for (String user : List.of("author", "contributor")) {
            assertNull(overview(user).get("media.bytes"), user);
            assertNull(overview(user).get("media.missingAlt"), user);
        }
    }

    @Test
    void accountsAndSystemOnlyForAdmins() {
        JsonPath admin = overview("admin");
        assertTrue(admin.getLong("users.admin") >= 1);
        assertTrue(admin.getLong("users.member") >= 1);
        assertTrue(admin.getLong("users.groups") >= 2, "seed groups");
        assertNotNull(admin.get("redirects"));
        assertEquals("dev", admin.getString("system.commit"), "no NEXURA_COMMIT in tests");
        assertTrue(admin.getString("system.version").matches("\\d+\\.\\d+\\.\\d+.*"), admin.getString("system.version"));
        assertNotNull(admin.get("system.builtAt"));
        assertNotNull(admin.get("system.startedAt"));
        assertNotNull(admin.get("system.schemaVersion"));
        assertTrue(admin.getString("system.postgres").matches("\\d+.*"));
        assertEquals("http://garage:3900", admin.getString("system.storage.endpoint"));
        assertEquals("media", admin.getString("system.storage.bucket"));
        assertFalse(admin.getBoolean("system.storage.reachable"), "no Garage in this test");
        assertNotNull(admin.get("system.theme.name"));
        assertTrue(admin.getLong("system.pluginsInstalled") >= admin.getLong("system.pluginsEnabled"));
        assertTrue(admin.getLong("terms.categories") >= 1);

        assertNotNull(overview("editor").get("redirects"));
        for (String user : List.of("editor", "author", "contributor")) {
            JsonPath overview = overview(user);
            assertNull(overview.get("users"), user);
            assertNull(overview.get("system"), user);
        }
        for (String user : List.of("author", "contributor")) {
            assertNull(overview(user).get("redirects"), user);
        }
    }

    @Test
    void membersAndGuestsGetNothing() {
        assertEquals(403, browsers.get("member").get(OVERVIEW).statusCode());
        assertEquals(401, given().get(OVERVIEW).statusCode());
    }

    private static JsonPath overview(String user) {
        var response = browsers.get(user).get(OVERVIEW);
        assertEquals(200, response.statusCode(), response.body().asString());
        return response.jsonPath();
    }
}

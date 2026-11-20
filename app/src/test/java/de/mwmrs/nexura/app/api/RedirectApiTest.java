package de.mwmrs.nexura.app.api;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import de.mwmrs.nexura.app.testing.Accounts;
import de.mwmrs.nexura.app.testing.Browser;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** {@code /api/v1/redirects} (SPEC §5.3, §8.1, §14). */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class RedirectApiTest {

    private static final String P = "rapi-";
    private static final String REDIRECTS = "/api/v1/redirects";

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
                "contributor", Role.CONTRIBUTOR).entrySet()) {
            long id = accounts.create(P + entry.getKey(), entry.getValue(), true);
            browsers.put(entry.getKey(), accounts.signedIn(P + entry.getKey(), id));
        }
    }

    @Test
    void onlyEditorsAndAdminsManageRedirects() {
        ExtractableResponse<Response> created = as("editor").api("POST", REDIRECTS,
                redirect("/" + P + "alt", "/ueber-uns", 301), null);
        assertEquals(201, created.statusCode(), created.body().asString());
        long id = created.jsonPath().getLong("id");
        assertEquals("\"0\"", created.header("ETag"));
        assertEquals(0, created.jsonPath().getLong("hits"));
        assertEquals(200, as("admin").get(REDIRECTS + "/" + id).statusCode());

        for (String user : List.of("author", "contributor")) {
            assertEquals(403, as(user).get(REDIRECTS).statusCode());
            assertEquals(403, as(user).get(REDIRECTS + "/" + id).statusCode());
            assertEquals(403, as(user).api("POST", REDIRECTS, redirect("/" + P + user, "/", 301), null)
                    .statusCode());
            assertEquals(403, as(user).api("DELETE", REDIRECTS + "/" + id, null, "\"0\"").statusCode());
        }
        assertEquals(401, given().get(REDIRECTS).statusCode());
    }

    @Test
    void createdRedirectsAreFollowedAndCounted() {
        long id = create("/" + P + "folgen", "/ueber-uns", 301);
        given().redirects().follow(false).get("/" + P + "folgen").then().statusCode(301)
                .header("Location", "/ueber-uns");
        create("/" + P + "weg", null, 410);
        given().redirects().follow(false).get("/" + P + "weg").then().statusCode(410);

        ExtractableResponse<Response> counted = as("editor").get(REDIRECTS + "/" + id);
        assertEquals(1, counted.jsonPath().getLong("hits"));
        // Hits do not change the version, so an open form can still save.
        assertEquals("\"0\"", counted.header("ETag"));

        ExtractableResponse<Response> updated = as("editor").api("PUT", REDIRECTS + "/" + id,
                redirect("/" + P + "folgen", "https://example.org/neu", 302), "\"0\"");
        assertEquals(200, updated.statusCode(), updated.body().asString());
        assertEquals(1, updated.jsonPath().getLong("hits"));
        given().redirects().follow(false).get("/" + P + "folgen").then().statusCode(302)
                .header("Location", "https://example.org/neu");

        assertEquals(204, as("editor").api("DELETE", REDIRECTS + "/" + id, null, "\"1\"").statusCode());
        given().redirects().follow(false).get("/" + P + "folgen").then().statusCode(404);
    }

    @Test
    void escapesAreStoredAsTheFilterSeesThem() {
        ExtractableResponse<Response> created = as("editor").api("POST", REDIRECTS,
                redirect("/" + P + "%c3%bcber", "/ueber-uns", 301), null);
        assertEquals("/" + P + "%C3%BCber", created.jsonPath().getString("sourcePath"));
        given().urlEncodingEnabled(false).redirects().follow(false).get("/" + P + "%c3%bcber").then().statusCode(301);
        given().urlEncodingEnabled(false).redirects().follow(false).get("/" + P + "%C3%BCber").then().statusCode(301);
    }

    @Test
    void updatesUseOptimisticLocking() {
        long id = create("/" + P + "version", "/", 301);
        Map<String, Object> change = redirect("/" + P + "version", "/ueber-uns", 301);
        assertEquals(428, as("editor").api("PUT", REDIRECTS + "/" + id, change, null).statusCode());
        assertEquals(409, as("editor").api("PUT", REDIRECTS + "/" + id, change, "\"3\"").statusCode());
        assertEquals("\"1\"", as("editor").api("PUT", REDIRECTS + "/" + id, change, "\"0\"").header("ETag"));
        assertEquals(409, as("editor").api("DELETE", REDIRECTS + "/" + id, null, "\"0\"").statusCode());
        assertEquals(404, as("editor").get(REDIRECTS + "/999999999").statusCode());
    }

    /** Sign-in, account and invitation links must keep working, and nobody may send them elsewhere. */
    @ParameterizedTest
    @ValueSource(strings = {"/login", "/logout", "/account", "/account/email/abc", "/password-reset",
            "/invite/abc", "/preview/abc", "/.well-known/security.txt", "/admin", "/admin/posts", "/api/v1/auth/me",
            "/q/health", "/media/abc/original.png", "/theme-assets/default/1/x.css", "/LOGIN"})
    void systemPathsCannotBeClaimed(String source) {
        ExtractableResponse<Response> rejected = as("admin").api("POST", REDIRECTS,
                redirect(source, "https://example.org/", 301), null);
        assertEquals(422, rejected.statusCode(), source);
        assertEquals("sourcePath", rejected.jsonPath().getString("errors[0].field"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/", "alt", "/alt/", "//example.org", "/a//b", "/a?b=1", "/a#b", "/a/../b",
            "/a\\b", "/ä", "/a b"})
    void invalidSourcesAreRejected(String source) {
        assertEquals(422, as("editor").api("POST", REDIRECTS, redirect(source, "/", 301), null).statusCode(),
                source);
    }

    @ParameterizedTest
    @ValueSource(strings = {"//example.org", "/\\example.org", "javascript:alert(1)", "data:text/html,x",
            "ftp://example.org", "https://", "relativ", "/a b", "https://exa mple.org"})
    void unsafeTargetsAreRejected(String target) {
        ExtractableResponse<Response> rejected = as("editor").api("POST", REDIRECTS,
                redirect("/" + P + "ziel", target, 301), null);
        assertEquals(422, rejected.statusCode(), target);
        assertEquals("targetPath", rejected.jsonPath().getString("errors[0].field"));
    }

    @Test
    void archivesOfOldSitesMayBeRedirected() {
        create("/category/" + P + "alt", "/category/neuigkeiten", 301);
        create("/" + P + "feed-alt", "/feed", 301);
    }

    @Test
    void statusAndTargetMustFit() {
        assertEquals(422, as("editor").api("POST", REDIRECTS, redirect("/" + P + "s", "/", 307), null).statusCode());
        assertEquals(422, as("editor").api("POST", REDIRECTS, redirect("/" + P + "s", "/", 410), null).statusCode());
        assertEquals(422, as("editor").api("POST", REDIRECTS, redirect("/" + P + "s", null, 301), null).statusCode());
        create("/" + P + "doppelt", "/", 301);
        assertEquals(422, as("editor").api("POST", REDIRECTS, redirect("/" + P + "doppelt", "/x", 302), null)
                .statusCode());
    }

    @Test
    void loopsAreRejected() {
        assertEquals(422, as("editor").api("POST", REDIRECTS,
                redirect("/" + P + "selbst", "/" + P + "selbst?x=1", 301), null).statusCode());
        create("/" + P + "a", "/" + P + "b", 301);
        create("/" + P + "b", "/" + P + "c", 301);
        ExtractableResponse<Response> loop = as("editor").api("POST", REDIRECTS,
                redirect("/" + P + "c", "/" + P + "a", 301), null);
        assertEquals(422, loop.statusCode());
        assertEquals("targetPath", loop.jsonPath().getString("errors[0].field"));
        create("/" + P + "c", "/ueber-uns", 301);
    }

    /** SPEC §7.2: own absolute targets become paths, also for the loop check. */
    @Test
    void ownAbsoluteTargetsBecomePaths() {
        long id = create("/" + P + "alt-absolut", "https://nexura.test/" + P + "neu?x=1", 301);
        assertEquals("/" + P + "neu?x=1", as("editor").get(REDIRECTS + "/" + id).jsonPath().getString("targetPath"));
        assertEquals(422, as("editor").api("POST", REDIRECTS,
                redirect("/" + P + "neu", "https://nexura.test/" + P + "alt-absolut", 301), null).statusCode());
        long external = create("/" + P + "nach-aussen", "https://example.org/" + P + "neu", 302);
        assertEquals("https://example.org/" + P + "neu",
                as("editor").get(REDIRECTS + "/" + external).jsonPath().getString("targetPath"));
    }

    @Test
    void listIsOrderedAndSearchable() {
        create("/" + P + "liste-b", "/", 301);
        create("/" + P + "liste-a", "/" + P + "liste-ziel", 302);
        ExtractableResponse<Response> list = as("editor").get(REDIRECTS + "?q=" + P + "liste");
        assertEquals(List.of("/" + P + "liste-a", "/" + P + "liste-b"), list.jsonPath().getList("items.sourcePath"));
        assertEquals(2, list.jsonPath().getLong("total"));
        assertEquals(1, as("editor").get(REDIRECTS + "?q=liste-ziel").jsonPath().getLong("total"));
        assertEquals(422, as("editor").get(REDIRECTS + "?size=101").statusCode());
    }

    @Test
    void goneHasNoTarget() {
        long id = create("/" + P + "gone", null, 410);
        assertNull(as("editor").get(REDIRECTS + "/" + id).jsonPath().getString("targetPath"));
    }

    private static long create(String source, String target, int status) {
        ExtractableResponse<Response> created = as("editor").api("POST", REDIRECTS, redirect(source, target, status),
                null);
        assertEquals(201, created.statusCode(), created.body().asString());
        return created.jsonPath().getLong("id");
    }

    private static Map<String, Object> redirect(String source, String target, int status) {
        Map<String, Object> input = new HashMap<>(Map.of("sourcePath", source, "statusCode", status));
        if (target != null) {
            input.put("targetPath", target);
        }
        return input;
    }

    private static Browser as(String user) {
        return browsers.get(user);
    }
}

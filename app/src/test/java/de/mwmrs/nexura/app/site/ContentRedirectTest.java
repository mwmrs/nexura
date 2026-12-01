package de.mwmrs.nexura.app.site;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.app.testing.Accounts;
import de.mwmrs.nexura.app.testing.Browser;
import de.mwmrs.nexura.app.testing.Fixtures;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.content.AclPermission;
import de.mwmrs.nexura.core.content.ContentAcl.PrincipalType;
import de.mwmrs.nexura.core.content.ContentStatus;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.content.Visibility;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Redirects to content (SPEC §8.1, #70) with real sessions: they lead only readers to the content
 * and tell nobody else its address.
 */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class ContentRedirectTest {

    private static final String P = "credir-";
    private static final String REDIRECTS = "/api/v1/redirects";
    private static final String NO_STORE = "private, no-store";

    @Inject
    Accounts accounts;

    @Inject
    Fixtures fixtures;

    @Inject
    EntityManager entityManager;

    private static Map<String, Browser> browsers;
    private static Map<String, Long> ids;

    @BeforeEach
    void signIn() {
        if (browsers != null) {
            return;
        }
        browsers = new HashMap<>();
        ids = new HashMap<>();
        for (var entry : Map.of("admin", Role.ADMIN, "editor", Role.EDITOR, "author", Role.AUTHOR).entrySet()) {
            long id = accounts.create(P + entry.getKey(), entry.getValue(), true);
            ids.put(entry.getKey(), id);
            browsers.put(entry.getKey(), accounts.signedIn(P + entry.getKey(), id));
        }
        for (String name : new String[] {"member", "reader"}) {
            long id = accounts.create(P + name, Role.MEMBER, false);
            ids.put(name, id);
            Browser browser = new Browser();
            assertEquals("/", local(browser.login(P + name, Accounts.PASSWORD, null).header("Location")));
            browsers.put(name, browser);
        }
    }

    @Test
    void publicContentRedirectsEveryone() {
        long id = redirect("/index.php/" + P + "offen", post("offen-neu", Visibility.PUBLIC));
        for (ExtractableResponse<Response> response : new ExtractableResponse[] {guest("/index.php/" + P + "offen"),
                as("member").get("/index.php/" + P + "offen")}) {
            assertEquals(301, response.statusCode());
            assertEquals(path("offen-neu"), response.header("Location"));
            assertEquals(NO_STORE, response.header("Cache-Control"));
        }
        assertEquals(2, hits(id));
    }

    @Test
    void membersContentSendsGuestsToTheLoginWithoutItsAddress() {
        String old = "/index.php/2020/05/12/" + P + "mitglieder";
        long id = redirect(old, post("mitglieder-neu", Visibility.MEMBERS));
        ExtractableResponse<Response> response = guest(old);
        assertEquals(302, response.statusCode());
        assertEquals("/login?next=" + old.replace("/", "%2F"), response.header("Location"));
        assertEquals(NO_STORE, response.header("Cache-Control"));
        assertFalse(response.headers().toString().contains("mitglieder-neu"));
        assertEquals(0, hits(id));

        ExtractableResponse<Response> member = as("member").get(old);
        assertEquals(301, member.statusCode());
        assertEquals(path("mitglieder-neu"), member.header("Location"));
        assertEquals(1, hits(id));
    }

    @Test
    void theLoginLeadsBackToTheOldAddress() {
        String old = "/" + P + "gr%C3%BC%C3%9Fe";
        redirect(old, post("gruesse-neu", Visibility.MEMBERS));
        ExtractableResponse<Response> guest = given().urlEncodingEnabled(false).redirects().follow(false)
                .get("/" + P + "gr%c3%bc%c3%9fe").then().extract();
        assertEquals(302, guest.statusCode());
        String next = URLDecoder.decode(guest.header("Location").substring("/login?next=".length()),
                StandardCharsets.UTF_8);

        accounts.create(P + "fresh", Role.MEMBER, false);
        Browser browser = new Browser();
        browser.get("/login");
        ExtractableResponse<Response> login = browser.post("/login", "login", P + "fresh", "password",
                Accounts.PASSWORD, "next", next);
        String location = local(login.header("Location"));
        assertEquals(old.toLowerCase(), location.toLowerCase());
        ExtractableResponse<Response> target = given().urlEncodingEnabled(false).redirects().follow(false)
                .cookie(Browser.SESSION, browser.cookie(Browser.SESSION)).get(location).then().extract();
        assertEquals(301, target.statusCode());
        assertEquals(path("gruesse-neu"), target.header("Location"));
    }

    @Test
    void restrictedContentLooksLikeAnUnknownPath() {
        String old = "/" + P + "geheim";
        long content = post("geheim-neu", Visibility.RESTRICTED);
        long id = redirect(old, content);
        fixtures.acl(content, PrincipalType.USER, ids.get("reader"), AclPermission.READ);

        for (String user : new String[] {null, "member", "editor"}) {
            ExtractableResponse<Response> hidden = user == null ? guest(old) : as(user).get(old);
            ExtractableResponse<Response> missing = user == null ? guest("/" + P + "nichts")
                    : as(user).get("/" + P + "nichts");
            assertEquals(404, hidden.statusCode(), user);
            assertEquals(missing.body().asString().replace("nichts", "geheim"), hidden.body().asString(), user);
            assertEquals(missing.header("Cache-Control"), hidden.header("Cache-Control"));
            assertFalse(hidden.headers().toString().contains("geheim-neu"));
            assertNull(hidden.header("Location"));
        }
        assertEquals(0, hits(id));
        for (String user : new String[] {"admin", "author", "reader"}) {
            assertEquals(301, as(user).get(old).statusCode(), user);
            assertEquals(path("geheim-neu"), as(user).get(old).header("Location"), user);
        }
    }

    @Test
    void pagesFollowTheInheritedVisibility() {
        long parent = fixtures.content(ContentType.PAGE, P + "eltern", Visibility.RESTRICTED, ids.get("author"), null,
                false, null);
        long child = fixtures.content(ContentType.PAGE, P + "kind", Visibility.PUBLIC, ids.get("author"), parent,
                true, null);
        redirect("/" + P + "altes-kind", child);
        assertEquals(404, guest("/" + P + "altes-kind").statusCode());
        assertEquals("/" + P + "eltern/" + P + "kind", as("admin").get("/" + P + "altes-kind").header("Location"));
    }

    @Test
    void onlyLiveContentIsATarget() {
        long draft = fixtures.content(ContentType.POST, P + "entwurf", Visibility.PUBLIC, ids.get("author"), null,
                false, null, ContentStatus.DRAFT, null);
        redirect("/" + P + "alter-entwurf", draft);
        assertEquals(404, guest("/" + P + "alter-entwurf").statusCode());
        assertEquals(404, as("admin").get("/" + P + "alter-entwurf").statusCode());

        long planned = fixtures.content(ContentType.POST, P + "geplant", Visibility.PUBLIC, ids.get("author"), null,
                false, null, ContentStatus.PUBLISHED, OffsetDateTime.now().plusDays(1));
        redirect("/" + P + "alt-geplant", planned);
        assertEquals(404, guest("/" + P + "alt-geplant").statusCode());
        // The admin shows the redirect even if the content has no address yet.
        assertEquals(200, as("admin").get(REDIRECTS + "?q=" + P + "alter-entwurf").statusCode());
    }

    @Test
    void theTargetFollowsTheContent() {
        long content = post("umbenannt", Visibility.PUBLIC);
        long id = redirect("/" + P + "umzug", content);
        sql("UPDATE content SET slug = '" + P + "neuer-name' WHERE id = " + content);
        assertEquals(path("neuer-name"), guest("/" + P + "umzug").header("Location"));

        // The address became a redirect of its own, then the content is gone.
        sql("INSERT INTO redirect (source_path, target_path, status_code) VALUES ('" + path("neuer-name") + "', '/"
                + P + "umzug', 301)");
        assertEquals(404, guest("/" + P + "umzug").statusCode());
        sql("DELETE FROM content WHERE id = " + content);
        assertEquals(0, count("SELECT count(*) FROM redirect WHERE id = " + id));
    }

    @Test
    void aRedirectFromItsOwnAddressIsIgnored() {
        long page = fixtures.content(ContentType.PAGE, P + "selbst", Visibility.PUBLIC, ids.get("author"), null, false,
                null);
        redirect("/" + P + "selbst", page);
        assertEquals(200, guest("/" + P + "selbst").statusCode());
    }

    @Test
    void theAdminHidesRedirectsToHiddenContent() {
        long restricted = redirect("/" + P + "admin-geheim", post("admin-geheim-neu", Visibility.RESTRICTED));
        long members = redirect("/" + P + "admin-mitglieder", post("admin-mitglieder-neu", Visibility.MEMBERS));

        assertEquals(1, as("editor").get(REDIRECTS + "?q=" + P + "admin-").jsonPath().getLong("total"));
        assertEquals(0, as("editor").get(REDIRECTS + "?q=admin-geheim-neu").jsonPath().getLong("total"));
        assertEquals(404, as("editor").get(REDIRECTS + "/" + restricted).statusCode());
        assertEquals(404, as("editor").api("PUT", REDIRECTS + "/" + restricted,
                Map.of("sourcePath", "/" + P + "x", "targetPath", "/", "statusCode", 301), "\"0\"").statusCode());
        assertEquals(404, as("editor").api("DELETE", REDIRECTS + "/" + restricted, null, "\"0\"").statusCode());

        assertEquals(2, as("admin").get(REDIRECTS + "?q=" + P + "admin-").jsonPath().getLong("total"));
        assertEquals(path("admin-geheim-neu"),
                as("admin").get(REDIRECTS + "/" + restricted).jsonPath().getString("targetPath"));
        assertEquals(P + "admin-mitglieder-neu",
                as("editor").get(REDIRECTS + "/" + members).jsonPath().getString("contentTitle"));
    }

    @Test
    void theAdminKeepsOrReplacesTheContent() {
        long content = post("behalten-neu", Visibility.MEMBERS);
        long other = post("anderer", Visibility.MEMBERS);
        long id = redirect("/" + P + "behalten", content);
        Browser editor = as("editor");
        ExtractableResponse<Response> kept = editor.api("PUT", REDIRECTS + "/" + id,
                Map.of("sourcePath", "/" + P + "behalten-2", "contentId", content, "statusCode", 302), "\"0\"");
        assertEquals(200, kept.statusCode(), kept.body().asString());
        assertEquals(content, kept.jsonPath().getLong("contentId"));
        assertEquals(302, as("member").get("/" + P + "behalten-2").statusCode());

        assertEquals("contentId", error(editor, id, Map.of("sourcePath", "/" + P + "b", "contentId", other,
                "statusCode", 301)));
        assertEquals("targetPath", error(editor, id, Map.of("sourcePath", "/" + P + "b", "contentId", content,
                "targetPath", "/x", "statusCode", 301)));
        assertEquals("statusCode", error(editor, id, Map.of("sourcePath", "/" + P + "b", "contentId", content,
                "statusCode", 410)));
        assertEquals("targetPath", error(editor, id, Map.of("sourcePath", path("behalten-neu"), "contentId", content,
                "statusCode", 301)));
        assertEquals(422, editor.api("POST", REDIRECTS, Map.of("sourcePath", "/" + P + "neu", "contentId", content,
                "statusCode", 301), null).statusCode());
        // A fixed redirect from the content's address back to the source would be a loop.
        assertEquals(422, editor.api("POST", REDIRECTS, Map.of("sourcePath", path("behalten-neu"), "targetPath",
                "/" + P + "behalten-2", "statusCode", 301), null).statusCode());

        ExtractableResponse<Response> fixed = editor.api("PUT", REDIRECTS + "/" + id,
                Map.of("sourcePath", "/" + P + "behalten-2", "targetPath", "/ueber-uns", "statusCode", 301), "\"1\"");
        assertEquals(200, fixed.statusCode(), fixed.body().asString());
        assertNull(fixed.jsonPath().get("contentId"));
        assertEquals("/ueber-uns", guest("/" + P + "behalten-2").header("Location"));
    }

    @Test
    void aRedirectHasExactlyOneTarget() {
        long content = post("ein-ziel", Visibility.PUBLIC);
        for (String values : new String[] {"'/x', " + content + ", 301", "NULL, NULL, 301", "NULL, " + content + ", 410",
                "'/x', NULL, 410"}) {
            assertThrows(RuntimeException.class, () -> sql("INSERT INTO redirect (source_path, target_path, content_id,"
                    + " status_code) VALUES ('/" + P + "ziel', " + values + ")"), values);
        }
    }

    private static String error(Browser browser, long id, Map<String, Object> body) {
        ExtractableResponse<Response> response = browser.api("PUT", REDIRECTS + "/" + id, body, "\"1\"");
        assertEquals(422, response.statusCode(), response.body().asString());
        return response.jsonPath().getString("errors[0].field");
    }

    private long post(String slug, Visibility visibility) {
        return fixtures.content(ContentType.POST, P + slug, visibility, ids.get("author"), null, false, null);
    }

    private static String local(String location) {
        return location.replaceFirst("^https?://[^/]+", "");
    }

    /** Fixtures are published at 2000-01-01 00:00 UTC. */
    private static String path(String slug) {
        return "/2000/01/" + P + slug;
    }

    private long redirect(String source, long contentId) {
        return count("INSERT INTO redirect (source_path, content_id, status_code) VALUES ('" + source + "', "
                + contentId + ", 301) RETURNING id");
    }

    private long hits(long id) {
        return count("SELECT hits FROM redirect WHERE id = " + id);
    }

    private long count(String sql) {
        return QuarkusTransaction.requiringNew().call(() -> ((Number) entityManager.createNativeQuery(sql)
                .getSingleResult()).longValue());
    }

    private void sql(String sql) {
        QuarkusTransaction.requiringNew().run(() -> assertTrue(entityManager.createNativeQuery(sql).executeUpdate() > 0));
    }

    private static ExtractableResponse<Response> guest(String path) {
        return given().redirects().follow(false).get(path).then().extract();
    }

    private static Browser as(String user) {
        return browsers.get(user);
    }
}

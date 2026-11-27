package de.mwmrs.nexura.app.api;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.app.testing.Accounts;
import de.mwmrs.nexura.app.testing.Browser;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

/** {@code /api/v1/auth}: the admin learns who is signed in and can sign out (SPEC §14). */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class AuthApiTest {

    @Inject
    Accounts accounts;

    @Test
    void meNeedsACompleteSession() {
        assertEquals(401, new Browser().get("/api/v1/auth/me").statusCode());

        accounts.create("api-pending", Role.EDITOR, true);
        Browser pending = new Browser();
        assertTrue(path(pending.login("api-pending", Accounts.PASSWORD, "/admin/").header("Location")).startsWith("/login/2fa?"));
        assertEquals(401, pending.get("/api/v1/auth/me").statusCode());
    }

    @Test
    void meDescribesTheUserWithoutCaching() {
        long id = accounts.create("api-editor", Role.EDITOR, true);
        Browser browser = signedIn("api-editor", id);

        ExtractableResponse<Response> me = browser.get("/api/v1/auth/me");
        assertEquals(200, me.statusCode());
        assertEquals("private, no-store", me.header("Cache-Control"));
        assertEquals(id, me.jsonPath().getLong("id"));
        assertEquals("api-editor", me.jsonPath().getString("username"));
        assertEquals("editor", me.jsonPath().getString("role"));
        assertNotNull(me.jsonPath().getString("csrfToken"));
    }

    @Test
    void membersSeeTheirRoleSoTheAdminCanTurnThemAway() {
        accounts.create("api-member", Role.MEMBER, false);
        Browser member = new Browser();
        assertEquals(303, member.login("api-member", Accounts.PASSWORD, null).statusCode());
        assertEquals("member", member.get("/api/v1/auth/me").jsonPath().getString("role"));
    }

    @Test
    void logoutNeedsTheCsrfHeader() {
        long id = accounts.create("api-logout", Role.AUTHOR, true);
        Browser browser = signedIn("api-logout", id);
        String token = browser.get("/api/v1/auth/me").jsonPath().getString("csrfToken");

        assertEquals(403, browser.post(given(), "/api/v1/auth/logout").statusCode());
        assertEquals(403, browser.post(given().header("X-CSRF-Token", "wrong"), "/api/v1/auth/logout").statusCode());
        assertEquals(403, browser.post(given().header("X-CSRF-Token", token).header("Sec-Fetch-Site", "cross-site"),
                "/api/v1/auth/logout").statusCode());
        assertEquals(1, accounts.sessions(id).size());

        ExtractableResponse<Response> logout = browser.post(given().header("X-CSRF-Token", token), "/api/v1/auth/logout");
        assertEquals(204, logout.statusCode());
        assertEquals("\"cache\"", logout.header("Clear-Site-Data"));
        assertTrue(accounts.sessions(id).isEmpty());
        assertEquals(401, browser.get("/api/v1/auth/me").statusCode());
    }

    @Test
    void otherApiPathsStayDenied() {
        accounts.create("api-other", Role.MEMBER, false);
        Browser member = new Browser();
        member.login("api-other", Accounts.PASSWORD, null);
        assertEquals(403, member.get("/api/internal").statusCode());
        assertEquals(404, member.get("/api/v1/unknown").statusCode());
    }

    private Browser signedIn(String username, long id) {
        Browser browser = new Browser();
        browser.login(username, Accounts.PASSWORD, "/admin/");
        browser.get("/login/2fa");
        assertEquals("/admin/", path(browser.post("/login/2fa", "code", accounts.code(id), "next", "/admin/")
                .header("Location")));
        return browser;
    }

    private static String path(String location) {
        return location.replaceFirst("^https?://[^/]+", "");
    }
}

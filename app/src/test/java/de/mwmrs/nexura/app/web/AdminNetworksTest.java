package de.mwmrs.nexura.app.web;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;

import de.mwmrs.nexura.app.testing.Accounts;
import de.mwmrs.nexura.app.testing.Browser;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Optional restriction of the admin area to networks (SPEC §13.4). The test client 127.0.0.1 is a
 * trusted proxy, so each {@link Browser} brings its client IP in {@code X-Forwarded-For}.
 */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
@TestProfile(AdminNetworksTest.Restricted.class)
class AdminNetworksTest {

    private static final String INSIDE = "198.51.100.";
    private static final String OUTSIDE = "203.0.113.";

    public static class Restricted implements QuarkusTestProfile {

        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("nexura.admin.allowed-networks", "198.51.100.0/24, 2001:db8:ff::/48");
        }
    }

    @Inject
    Accounts accounts;

    @Test
    void adminShellOnlyFromAllowedNetworks() {
        assertEquals(200, new Browser(INSIDE + "1").get("/admin/").statusCode());
        assertEquals(200, new Browser("2001:db8:ff:1::1").get("/admin/posts/42").statusCode());

        for (String path : new String[] {"/admin", "/admin/", "/admin/posts/42", "/admin/assets/missing.js"}) {
            var response = new Browser(OUTSIDE + "1").get(path);
            assertEquals(404, response.statusCode(), path);
            assertEquals("private, no-store", response.header("Cache-Control"), path);
        }
    }

    @Test
    void forwardedHeadersCountOnlyFromTrustedProxies() {
        // Without a header the client is the proxy itself (127.0.0.1), which is not allowed.
        assertEquals(404, given().redirects().follow(false).get("/admin/").statusCode());
        // An untrusted hop on the right wins over an allowed address the client wrote itself.
        assertEquals(404, given().header("X-Forwarded-For", INSIDE + "9, " + OUTSIDE + "9").get("/admin/").statusCode());
    }

    @Test
    void staffEndpointsAreClosedOutsideButMembersStillReachTheirs() {
        long id = accounts.create("net-editor", Role.EDITOR, true);

        Browser inside = signedIn(new Browser(INSIDE + "2"), "net-editor", id);
        assertEquals(200, inside.get("/api/v1/terms").statusCode());
        assertEquals(200, inside.get("/api/v1/auth/me").statusCode());

        Browser outside = signedIn(new Browser(OUTSIDE + "2"), "net-editor", id);
        assertEquals(404, outside.get("/api/v1/terms").statusCode());
        assertEquals(404, outside.get("/admin/").statusCode());
        // Endpoints for every signed-in user (e.g. the comment form) stay open.
        assertEquals(200, outside.get("/api/v1/auth/me").statusCode());
        assertEquals(200, outside.get("/account").statusCode());
        // Without a session the security checks answer first.
        assertEquals(401, new Browser(OUTSIDE + "3").get("/api/v1/terms").statusCode());
    }

    @Test
    void publicSiteAndLoginStayOpen() {
        Browser outside = new Browser(OUTSIDE + "4");
        assertEquals(200, outside.get("/").statusCode());
        assertEquals(200, outside.get("/login").statusCode());
    }

    private Browser signedIn(Browser browser, String username, long id) {
        browser.login(username, Accounts.PASSWORD, null);
        browser.get("/login/2fa");
        assertEquals(303, browser.post("/login/2fa", "code", accounts.code(id)).statusCode());
        return browser;
    }
}

package de.mwmrs.nexura.app.auth;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.app.testing.Accounts;
import de.mwmrs.nexura.app.testing.Browser;
import de.mwmrs.nexura.app.testing.Mails;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.auth.Tokens;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** "Trust this device": skips the second factor at login, never the password or the re-auth (SPEC §13.2). */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class TrustedDeviceTest {

    private static final String DEVICE = "__Host-nexura-device";
    private static final String NEW_PASSWORD = "ein ganz neues langes passwort";

    @Inject
    Accounts accounts;

    @Inject
    MockMailbox mailbox;

    @Test
    void aTrustedDeviceSkipsOnlyTheSecondFactor() {
        long id = accounts.create("trust-skip", Role.AUTHOR, true);
        Browser browser = new Browser();
        browser.login("trust-skip", Accounts.PASSWORD, "/admin/");
        assertThat(browser.get("/login/2fa").body().asString(), containsString("Diesem Gerät 30 Tage vertrauen"));
        ExtractableResponse<Response> confirmed = browser.post("/login/2fa", "code", accounts.code(id), "trust", "1",
                "next", "/admin/");
        assertEquals(303, confirmed.statusCode());

        String setCookie = confirmed.headers().getValues("Set-Cookie").stream()
                .filter(c -> c.startsWith(DEVICE + "=")).findFirst().orElseThrow();
        assertThat(setCookie, containsString("Max-Age=2592000"));
        assertThat(setCookie, containsString("Path=/"));
        assertThat(setCookie, containsString("Secure"));
        assertThat(setCookie, containsString("HttpOnly"));
        assertThat(setCookie, containsString("SameSite=Strict"));
        assertThat(setCookie, not(containsString("Domain")));
        String token = browser.cookie(DEVICE);
        assertTrue(Tokens.wellFormed(token));
        // Only the hash is stored.
        assertEquals(List.of(Tokens.hash(token)), accounts.trustedDevices(id));
        assertEquals(1, accounts.events(id, "device_trusted"));

        // Next login on this device: password only, straight to the target.
        Browser again = onDevice(token);
        ExtractableResponse<Response> login = again.login("trust-skip", Accounts.PASSWORD, "/admin/");
        assertEquals(303, login.statusCode());
        assertEquals("/admin/", path(login.header("Location")));
        assertEquals(200, again.get("/api/v1/auth/me").statusCode());

        // The password is still needed.
        Browser wrong = onDevice(token);
        ExtractableResponse<Response> refused = wrong.login("trust-skip", "falsches passwort!", "/admin/");
        assertEquals(200, refused.statusCode());
        assertThat(refused.body().asString(), containsString("Anmeldung fehlgeschlagen"));
        assertEquals(401, wrong.get("/api/v1/auth/me").statusCode());

        // Sensitive actions still need password and code (SPEC §13.3).
        String account = again.get("/account").body().asString();
        assertThat(account, containsString("/account/reauth"));
        assertThat(account, not(containsString("name=\"repeat\"")));
        assertThat(account, containsString("Vertrauenswürdige Geräte"));
        assertThat(account, containsString("(dieses Gerät)"));
        again.get("/account/reauth?next=%2Faccount");
        assertThat(again.post("/account/reauth", "password", Accounts.PASSWORD, "next", "/account").body().asString(),
                containsString("Anmeldung fehlgeschlagen"));
    }

    @Test
    void withoutTheCheckboxTheDeviceIsNotTrusted() {
        long id = accounts.create("trust-none", Role.AUTHOR, true);
        Browser browser = new Browser();
        browser.login("trust-none", Accounts.PASSWORD, "/admin/");
        browser.get("/login/2fa");
        ExtractableResponse<Response> confirmed = browser.post("/login/2fa", "code", accounts.code(id),
                "next", "/admin/");
        assertEquals(303, confirmed.statusCode());
        assertNull(browser.cookie(DEVICE));
        assertEquals(List.of(), accounts.trustedDevices(id));
    }

    @Test
    void theDeviceCountsOnlyForItsAccountAndUntilItExpires() {
        long id = accounts.create("trust-bound", Role.AUTHOR, true);
        accounts.create("trust-other", Role.AUTHOR, true);
        String token = trust("trust-bound", id);

        assertSecondFactorAsked(onDevice(token), "trust-other");

        accounts.expireTrustedDevices(id);
        assertSecondFactorAsked(onDevice(token), "trust-bound");
    }

    @Test
    void changingThePasswordWithdrawsTheTrust() {
        long id = accounts.create("trust-password", Role.AUTHOR, true);
        String token = trust("trust-password", id);
        Browser browser = onDevice(token);
        browser.login("trust-password", Accounts.PASSWORD, "/");
        browser.get("/account/reauth?next=%2Faccount");
        browser.post("/account/reauth", "password", Accounts.PASSWORD, "code", accounts.code(id), "next", "/account");
        assertThat(browser.post("/account/password", "password", NEW_PASSWORD, "repeat", NEW_PASSWORD)
                .body().asString(), containsString("Das Passwort wurde geändert"));

        assertEquals(List.of(), accounts.trustedDevices(id));
        Browser again = onDevice(token);
        ExtractableResponse<Response> login = again.login("trust-password", NEW_PASSWORD, "/");
        assertTrue(login.header("Location").contains("/login/2fa"), login.header("Location"));
    }

    @Test
    void theAccountPageWithdrawsTheTrustOfOneOrAllDevices() {
        long id = accounts.create("trust-account", Role.AUTHOR, true);
        String first = trust("trust-account", id);
        String second = accounts.trustDevice(id);
        Browser browser = onDevice(first);
        browser.login("trust-account", Accounts.PASSWORD, "/");
        browser.get("/account");

        // The other device, without re-authentication.
        ExtractableResponse<Response> revoked = browser.post("/account/devices/revoke", "id", Tokens.hash(second));
        assertEquals(200, revoked.statusCode());
        assertThat(revoked.body().asString(), containsString("Das Gerät fragt bei der nächsten Anmeldung"));
        assertEquals(List.of(Tokens.hash(first)), accounts.trustedDevices(id));
        assertTrue(browser.cookie(DEVICE) != null);
        assertSecondFactorAsked(onDevice(second), "trust-account");

        // This device: the cookie goes too.
        browser.post("/account/devices/revoke", "id", Tokens.hash(first));
        assertEquals(List.of(), accounts.trustedDevices(id));
        assertNull(browser.cookie(DEVICE));
        assertEquals(2, accounts.events(id, "trusted_devices_revoked"));
    }

    @Test
    void signingOutEverywhereElseKeepsOnlyThisDevice() {
        long id = accounts.create("trust-elsewhere", Role.AUTHOR, true);
        String other = accounts.trustDevice(id);
        String current = trust("trust-elsewhere", id);
        Browser browser = onDevice(current);
        browser.login("trust-elsewhere", Accounts.PASSWORD, "/");
        browser.get("/account/reauth?next=%2Faccount");
        browser.post("/account/reauth", "password", Accounts.PASSWORD, "code", accounts.code(id), "next", "/account");

        assertThat(browser.post("/account/sessions/revoke-others").body().asString(),
                containsString("Andere Geräte fragen bei der nächsten Anmeldung wieder nach dem Code"));
        assertEquals(List.of(Tokens.hash(current)), accounts.trustedDevices(id));
        assertSecondFactorAsked(onDevice(other), "trust-elsewhere");
    }

    @Test
    void anAdminEndingTheSessionsOrResettingTwoFactorWithdrawsTheTrust() {
        long adminId = accounts.create("trust-admin", Role.ADMIN, true);
        Browser admin = accounts.signedIn("trust-admin", adminId);
        long id = accounts.create("trust-target", Role.AUTHOR, true);

        String token = trust("trust-target", id);
        assertEquals(200, admin.api("DELETE", "/api/v1/users/" + id + "/sessions", null, null).statusCode());
        assertEquals(List.of(), accounts.trustedDevices(id));
        assertSecondFactorAsked(onDevice(token), "trust-target");

        trust("trust-target", id);
        assertEquals(200, admin.api("DELETE", "/api/v1/users/" + id + "/totp", null, null).statusCode());
        assertEquals(List.of(), accounts.trustedDevices(id));

        long deactivated = accounts.create("trust-deactivated", Role.AUTHOR, true);
        accounts.trustDevice(deactivated);
        Map<String, Object> input = Map.of("username", "trust-deactivated", "email",
                "trust-deactivated@example.test", "displayName", "trust-deactivated", "slug", "trust-deactivated",
                "role", "author", "active", false);
        assertEquals(200, admin.api("PUT", "/api/v1/users/" + deactivated, input, "\"0\"").statusCode());
        assertEquals(List.of(), accounts.trustedDevices(deactivated));
    }

    @Test
    void aPasswordResetWithdrawsTheTrust() {
        long id = accounts.create("trust-reset", Role.MEMBER, false);
        accounts.trustDevice(id);
        Browser browser = new Browser();
        browser.get("/password-reset");
        browser.post("/password-reset", "email", "trust-reset@example.test");
        browser.get(Mails.link(Mails.await(mailbox, "trust-reset@example.test")));
        browser.get("/password-reset/new");
        assertThat(browser.post("/password-reset/new", "password", NEW_PASSWORD, "repeat", NEW_PASSWORD)
                .body().asString(), containsString("Passwort gespeichert"));
        assertEquals(List.of(), accounts.trustedDevices(id));
    }

    @Test
    void switchingTwoFactorOffWithdrawsTheTrust() {
        long id = accounts.create("trust-disable", Role.MEMBER, true);
        String token = trust("trust-disable", id);
        Browser browser = onDevice(token);
        browser.login("trust-disable", Accounts.PASSWORD, "/");
        browser.get("/account/reauth?next=%2Faccount");
        browser.post("/account/reauth", "password", Accounts.PASSWORD, "code", accounts.code(id), "next", "/account");
        browser.get("/account");
        assertThat(browser.post("/account/2fa/disable").body().asString(), containsString("ausgeschaltet"));
        assertEquals(List.of(), accounts.trustedDevices(id));
    }

    @Test
    void aNewAuthenticatorWithdrawsTheTrust() {
        long id = accounts.create("trust-new-phone", Role.AUTHOR, true);
        accounts.trustDevice(id);
        Browser browser = accounts.signedIn("trust-new-phone", id);
        assertEquals(200, browser.get("/account/2fa").statusCode());
        String code = accounts.pendingSetupCode(Tokens.hash(browser.cookie(Browser.SESSION)), id);
        assertThat(browser.post("/account/2fa", "code", code).body().asString(), containsString("Recovery-Codes"));
        assertEquals(List.of(), accounts.trustedDevices(id));
    }

    /** Signs in with the second factor and "trust this device"; returns the device token. */
    private String trust(String username, long id) {
        Browser browser = new Browser();
        browser.login(username, Accounts.PASSWORD, "/");
        browser.get("/login/2fa");
        assertEquals(303, browser.post("/login/2fa", "code", accounts.code(id), "trust", "1", "next", "/")
                .statusCode());
        return browser.cookie(DEVICE);
    }

    /** A new browser that has the device cookie (as after closing the browser). */
    private static Browser onDevice(String token) {
        Browser browser = new Browser();
        browser.cookie(DEVICE, token);
        return browser;
    }

    private static void assertSecondFactorAsked(Browser browser, String username) {
        ExtractableResponse<Response> login = browser.login(username, Accounts.PASSWORD, "/");
        assertEquals(303, login.statusCode());
        assertTrue(login.header("Location").contains("/login/2fa"), login.header("Location"));
        assertEquals(401, browser.get("/api/v1/auth/me").statusCode());
    }

    private static String path(String location) {
        return location.replaceFirst("^https?://[^/]+", "");
    }
}

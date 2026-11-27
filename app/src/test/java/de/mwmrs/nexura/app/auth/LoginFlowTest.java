package de.mwmrs.nexura.app.auth;

import static io.restassured.RestAssured.given;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.app.testing.Accounts;
import de.mwmrs.nexura.app.testing.Browser;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.auth.AuthService;
import de.mwmrs.nexura.core.auth.Tokens;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** Login with password, second factor and mandatory steps (SPEC §13.1–13.4). */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class LoginFlowTest {

    private static final Pattern RECOVERY_CODE = Pattern.compile("<code>([A-Z2-7]{4}(-[A-Z2-7]{4}){5})</code>");

    @Inject
    Accounts accounts;

    @Test
    void memberSignsInWithPassword() {
        accounts.create("login-member", Role.MEMBER, false);
        Browser browser = new Browser();
        ExtractableResponse<Response> response = browser.login("login-member", Accounts.PASSWORD, null);

        assertEquals(303, response.statusCode());
        assertEquals("/", path(response.header("Location")));
        String setCookie = response.headers().getValues("Set-Cookie").stream()
                .filter(c -> c.startsWith(Browser.SESSION + "=")).findFirst().orElseThrow();
        assertThat(setCookie, containsString("Path=/"));
        assertThat(setCookie, containsString("Secure"));
        assertThat(setCookie, containsString("HttpOnly"));
        assertThat(setCookie, containsString("SameSite=Strict"));
        assertThat(setCookie, not(containsString("Domain")));
        assertTrue(Tokens.wellFormed(browser.cookie(Browser.SESSION)));

        ExtractableResponse<Response> account = browser.get("/account");
        assertEquals(200, account.statusCode());
        assertThat(account.body().asString(), containsString("login-member@example.test"));
        assertEquals("private, no-store", account.header("Cache-Control"));
    }

    @Test
    void wrongPasswordAndUnknownUserGetTheSameAnswer() {
        accounts.create("login-same", Role.MEMBER, false);
        ExtractableResponse<Response> wrong = new Browser().login("login-same", "falsches passwort!", null);
        ExtractableResponse<Response> unknown = new Browser().login("login-nobody", "falsches passwort!", null);

        for (ExtractableResponse<Response> response : List.of(wrong, unknown)) {
            assertEquals(200, response.statusCode());
            assertThat(response.body().asString(), containsString(escape(AuthService.LOGIN_FAILED)));
            assertTrue(response.headers().getValues("Set-Cookie").stream()
                    .noneMatch(c -> c.startsWith(Browser.SESSION + "=")));
        }
        assertEquals(page(wrong), page(unknown));
    }

    @Test
    void accountIsLockedAfterRepeatedFailures() {
        long id = accounts.create("login-locked", Role.MEMBER, false);
        // 8 failures: locked for 16 seconds, long enough even on a slow machine.
        for (int i = 0; i < 8; i++) {
            new Browser().login("login-locked", "falsches passwort " + i, null);
        }
        assertNotNull(accounts.user(id).lockedUntil);
        assertEquals(1, accounts.events(id, "account_locked"));

        // Even the right password fails while the account is locked, with the same message.
        ExtractableResponse<Response> response = new Browser().login("login-locked", Accounts.PASSWORD, null);
        assertThat(response.body().asString(), containsString(escape(AuthService.LOGIN_FAILED)));
        assertTrue(accounts.events(id, "login_failure") >= 9);
    }

    @Test
    void ipIsThrottledAcrossAccounts() {
        Browser browser = new Browser();
        for (int i = 0; i < 20; i++) {
            browser.login("login-throttle-" + i, "falsches passwort", null);
        }
        accounts.create("login-throttled", Role.MEMBER, false);
        ExtractableResponse<Response> blocked = browser.login("login-throttled", Accounts.PASSWORD, null);
        assertThat(blocked.body().asString(), containsString(escape(AuthService.LOGIN_FAILED)));
        // Another client is not affected.
        assertEquals(303, new Browser().login("login-throttled", Accounts.PASSWORD, null).statusCode());
    }

    @Test
    void staffMustSetUpTwoFactorBeforeAnythingElse() {
        long id = accounts.create("login-setup", Role.EDITOR, false);
        Browser browser = new Browser();
        ExtractableResponse<Response> login = browser.login("login-setup", Accounts.PASSWORD, "/ueber-uns");
        assertEquals(303, login.statusCode());
        assertEquals("/login/2fa-setup?next=%2Fueber-uns", path(login.header("Location")));
        String pending = browser.cookie(Browser.SESSION);

        // The pending session reaches nothing but its step and logout.
        assertEquals("/login/2fa-setup", path(browser.get("/").header("Location")));
        assertEquals("/login/2fa-setup", path(browser.get("/account").header("Location")));
        assertEquals(401, browser.get("/api/v1/x").statusCode());

        ExtractableResponse<Response> setup = browser.get("/login/2fa-setup?next=%2Fueber-uns");
        assertEquals(200, setup.statusCode());
        assertThat(setup.body().asString(), containsString("<svg"));
        assertThat(setup.body().asString(), not(containsString("style=")));

        String code = accounts.pendingSetupCode(Tokens.hash(pending), id);
        ExtractableResponse<Response> done = browser.post("/login/2fa-setup", "code", code, "next", "/ueber-uns");
        assertEquals(200, done.statusCode());
        Matcher codes = RECOVERY_CODE.matcher(done.body().asString());
        int count = 0;
        while (codes.find()) {
            count++;
        }
        assertEquals(10, count);
        assertNotEquals(pending, browser.cookie(Browser.SESSION), "new session ID after 2FA");
        assertTrue(accounts.user(id).totpEnabled);

        assertEquals(200, browser.get("/ueber-uns").statusCode());
        assertEquals(1, accounts.events(id, "mfa_enabled"));
    }

    @Test
    void secondFactorRotatesTheSessionAndCodesCannotBeReused() {
        long id = accounts.create("login-totp", Role.AUTHOR, true);
        Browser browser = new Browser();
        ExtractableResponse<Response> login = browser.login("login-totp", Accounts.PASSWORD, null);
        assertEquals("/login/2fa", path(login.header("Location")));
        String pending = browser.cookie(Browser.SESSION);

        browser.get("/login/2fa");
        assertEquals(200, browser.post("/login/2fa", "code", "000000").statusCode());
        String code = accounts.code(id);
        ExtractableResponse<Response> verified = browser.post("/login/2fa", "code", code);
        assertEquals(303, verified.statusCode());
        assertEquals("/", path(verified.header("Location")));
        assertNotEquals(pending, browser.cookie(Browser.SESSION));

        // The old session ID is gone.
        Browser old = new Browser();
        old.cookie(Browser.SESSION, pending);
        assertEquals(302, old.get("/account").statusCode());

        // The same code does not work a second time (replay).
        Browser second = new Browser();
        second.login("login-totp", Accounts.PASSWORD, null);
        second.get("/login/2fa");
        ExtractableResponse<Response> replay = second.post("/login/2fa", "code", code);
        assertEquals(200, replay.statusCode());
        assertThat(replay.body().asString(), containsString(escape(AuthService.CODE_FAILED)));
        assertTrue(accounts.events(id, "mfa_failure") >= 2);
    }

    @Test
    void recoveryCodeWorksExactlyOnce() {
        long id = accounts.create("login-recovery", Role.EDITOR, false);
        Browser setup = new Browser();
        setup.login("login-recovery", Accounts.PASSWORD, null);
        setup.get("/login/2fa-setup");
        String body = setup.post("/login/2fa-setup",
                "code", accounts.pendingSetupCode(Tokens.hash(setup.cookie(Browser.SESSION)), id)).body().asString();
        Matcher m = RECOVERY_CODE.matcher(body);
        assertTrue(m.find());
        String recovery = m.group(1).toLowerCase();

        Browser first = new Browser();
        first.login("login-recovery", Accounts.PASSWORD, null);
        String form = first.get("/login/2fa").body().asString();
        Matcher limit = Pattern.compile("name=\"code\"[^>]*maxlength=\"(\\d+)\"").matcher(form);
        assertTrue(limit.find() && Integer.parseInt(limit.group(1)) >= recovery.length(), "the form takes a whole code");
        assertEquals(303, first.post("/login/2fa", "code", recovery).statusCode());
        assertEquals(1, accounts.events(id, "recovery_code_used"));

        Browser again = new Browser();
        again.login("login-recovery", Accounts.PASSWORD, null);
        again.get("/login/2fa");
        assertEquals(200, again.post("/login/2fa", "code", recovery).statusCode());
    }

    @Test
    void nextOnlyLeadsToLocalPaths() {
        accounts.create("login-next", Role.MEMBER, false);
        for (String next : List.of("//evil.example/x", "https://evil.example", "/\\evil.example")) {
            ExtractableResponse<Response> response = new Browser().login("login-next", Accounts.PASSWORD, next);
            assertEquals("/", path(response.header("Location")), next);
        }
        assertEquals("/mitglieder", path(new Browser().login("login-next", Accounts.PASSWORD, "/mitglieder")
                .header("Location")));
    }

    @Test
    void formsNeedTheirCsrfToken() {
        accounts.create("login-csrf", Role.MEMBER, false);
        Browser browser = new Browser();
        browser.get("/login");
        assertEquals(400, browser.post("/login", "login", "login-csrf", "password", Accounts.PASSWORD,
                "csrf", "wrong").statusCode());
        // A token without its pre-session cookie (other browser) is worthless.
        Browser other = new Browser();
        assertEquals(400, other.post("/login", "login", "login-csrf", "password", Accounts.PASSWORD,
                "csrf", browser.csrf()).statusCode());

        browser.get("/login");
        assertEquals(403, browser.post(given().header("Origin", "https://evil.example"), "/login",
                "login", "login-csrf", "password", Accounts.PASSWORD).statusCode());
        assertEquals(403, browser.post(given().header("Sec-Fetch-Site", "cross-site"), "/login",
                "login", "login-csrf", "password", Accounts.PASSWORD).statusCode());
        assertEquals(303, browser.post(given().header("Origin", "https://nexura.test")
                        .header("Sec-Fetch-Site", "same-origin"), "/login",
                "login", "login-csrf", "password", Accounts.PASSWORD).statusCode());

        // Session-bound forms: logout without the right token is refused.
        assertEquals(403, browser.post("/logout", "csrf", "wrong").statusCode());
    }

    @Test
    void logoutEndsTheSession() {
        long id = accounts.create("login-logout", Role.MEMBER, false);
        Browser browser = new Browser();
        browser.login("login-logout", Accounts.PASSWORD, null);
        String token = browser.cookie(Browser.SESSION);
        browser.get("/account");
        ExtractableResponse<Response> logout = browser.post("/logout");
        assertEquals(303, logout.statusCode());
        assertEquals("\"cache\"", logout.header("Clear-Site-Data"));
        assertNull(browser.cookie(Browser.SESSION));
        assertTrue(accounts.sessions(id).isEmpty());

        Browser stale = new Browser();
        stale.cookie(Browser.SESSION, token);
        assertEquals(200, stale.get("/").statusCode(), "a stale cookie never breaks the site");
        assertNull(stale.cookie(Browser.SESSION), "and is removed");
        assertEquals(1, accounts.events(id, "logout"));
    }

    private static String path(String location) {
        return location.replaceFirst("^https?://[^/]+", "");
    }

    /** The page without the per-request CSRF token. */
    private static String page(ExtractableResponse<Response> response) {
        return response.body().asString().replaceAll("name=\"csrf\" value=\"[^\"]*\"", "")
                .replaceAll("value=\"login-[a-z]+\"", "");
    }

    /** Qute escapes the message in HTML. */
    private static String escape(String text) {
        return text.replace("ä", "ä");
    }
}

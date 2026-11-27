package de.mwmrs.nexura.app.auth;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.app.testing.Accounts;
import de.mwmrs.nexura.app.testing.Browser;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.auth.Tokens;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.time.Duration;
import org.junit.jupiter.api.Test;

/** The account page: re-authentication, password, 2FA, sessions and timeouts (SPEC §13.2, §13.3). */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class AccountTest {

    private static final String NEW_PASSWORD = "ein ganz neues langes passwort";

    @Inject
    Accounts accounts;

    @Test
    void anonymousVisitorsAreSentToLogin() {
        ExtractableResponse<Response> response = new Browser().get("/account");
        assertEquals(302, response.statusCode());
        assertThat(response.header("Location"), containsString("/login?next=%2Faccount"));
    }

    @Test
    void staffFindTheAdminFromTheirAccount() {
        long editor = accounts.create("account-staff", Role.EDITOR, true);
        assertThat(accounts.signedIn("account-staff", editor).get("/account").body().asString(),
                containsString("<a href=\"/admin/profile\">Mein Profil</a>"));
        accounts.create("account-member", Role.MEMBER, false);
        assertThat(signedIn("account-member").get("/account").body().asString(),
                not(containsString("/admin/")));
    }

    @Test
    void sensitiveActionsNeedAFreshConfirmation() {
        long id = accounts.create("account-reauth", Role.MEMBER, false);
        Browser browser = signedIn("account-reauth");
        assertThat(browser.get("/account").body().asString(), containsString("name=\"repeat\""));

        accounts.age(Tokens.hash(browser.cookie(Browser.SESSION)), Duration.ofMinutes(11), Duration.ZERO);
        String page = browser.get("/account").body().asString();
        assertThat(page, not(containsString("name=\"repeat\"")));
        assertThat(page, containsString("/account/reauth"));

        ExtractableResponse<Response> refused = browser.post("/account/password", "password", NEW_PASSWORD,
                "repeat", NEW_PASSWORD);
        assertEquals(303, refused.statusCode());
        assertThat(refused.header("Location"), containsString("/account/reauth"));

        browser.get("/account/reauth?next=%2Faccount");
        assertThat(browser.post("/account/reauth", "password", "falsches passwort!", "next", "/account")
                .body().asString(), containsString("Anmeldung fehlgeschlagen"));
        ExtractableResponse<Response> confirmed = browser.post("/account/reauth", "password", Accounts.PASSWORD,
                "next", "/account");
        assertEquals(303, confirmed.statusCode());
        assertEquals(1, accounts.events(id, "reauth_success"));
        assertEquals(1, accounts.events(id, "reauth_failure"));

        browser.get("/account");
        assertThat(browser.post("/account/password", "password", NEW_PASSWORD, "repeat", NEW_PASSWORD)
                .body().asString(), containsString("Das Passwort wurde geändert"));
    }

    @Test
    void passwordChangeFollowsThePolicyAndEndsOtherSessions() {
        long id = accounts.create("account-password", Role.MEMBER, false);
        Browser other = signedIn("account-password");
        Browser browser = signedIn("account-password");
        browser.get("/account");

        assertThat(browser.post("/account/password", "password", "zu kurz", "repeat", "zu kurz").body().asString(),
                containsString("mindestens 12 Zeichen"));
        assertThat(browser.post("/account/password", "password", "123456789012", "repeat", "123456789012")
                .body().asString(), containsString("zu verbreitet"));
        assertThat(browser.post("/account/password", "password", NEW_PASSWORD, "repeat", NEW_PASSWORD + "x")
                .body().asString(), containsString("stimmen nicht überein"));
        assertThat(browser.post("/account/password", "password", Accounts.PASSWORD, "repeat", Accounts.PASSWORD)
                .body().asString(), containsString("vom bisherigen unterscheiden"));

        browser.post("/account/password", "password", NEW_PASSWORD, "repeat", NEW_PASSWORD);
        assertEquals(302, other.get("/account").statusCode(), "other session ended");
        assertEquals(200, browser.get("/account").statusCode(), "own session stays");
        assertEquals(1, accounts.sessions(id).size());
        assertEquals(303, new Browser().login("account-password", NEW_PASSWORD, null).statusCode());
        assertEquals(1, accounts.events(id, "password_changed"));
    }

    @Test
    void sessionsCanBeEndedOneByOneOrAllAtOnce() {
        long id = accounts.create("account-sessions", Role.MEMBER, false);
        Browser first = signedIn("account-sessions");
        Browser second = signedIn("account-sessions");
        Browser third = signedIn("account-sessions");

        String page = third.get("/account").body().asString();
        assertThat(page, containsString("(diese Sitzung)"));
        assertEquals(3, accounts.sessions(id).size());

        third.post("/account/sessions/revoke", "id", Tokens.hash(first.cookie(Browser.SESSION)));
        assertEquals(302, first.get("/account").statusCode());
        assertEquals(200, second.get("/account").statusCode());

        // Someone else's session cannot be ended.
        Browser stranger = signedIn(createdName("account-stranger"));
        stranger.get("/account");
        stranger.post("/account/sessions/revoke", "id", Tokens.hash(second.cookie(Browser.SESSION)));
        assertEquals(200, second.get("/account").statusCode());

        third.get("/account");
        third.post("/account/sessions/revoke-others");
        assertEquals(302, second.get("/account").statusCode());
        assertEquals(200, third.get("/account").statusCode());
        assertEquals(1, accounts.events(id, "sessions_revoked"));
    }

    @Test
    void endingSessionsNeedsAFreshConfirmation() {
        long id = accounts.create("account-sessions-reauth", Role.MEMBER, false);
        Browser other = signedIn("account-sessions-reauth");
        Browser browser = signedIn("account-sessions-reauth");
        accounts.age(Tokens.hash(browser.cookie(Browser.SESSION)), Duration.ofMinutes(11), Duration.ZERO);

        browser.get("/account");
        ExtractableResponse<Response> one = browser.post("/account/sessions/revoke", "id",
                Tokens.hash(other.cookie(Browser.SESSION)));
        assertEquals(303, one.statusCode());
        assertThat(one.header("Location"), containsString("/account/reauth"));
        browser.get("/account");
        ExtractableResponse<Response> all = browser.post("/account/sessions/revoke-others");
        assertEquals(303, all.statusCode());
        assertThat(all.header("Location"), containsString("/account/reauth"));
        assertEquals(200, other.get("/account").statusCode());
        assertEquals(2, accounts.sessions(id).size());
    }

    @Test
    void sessionsEndAfterIdleAndAbsoluteTimeout() {
        accounts.create("account-timeout", Role.MEMBER, false);
        Browser idle = signedIn("account-timeout");
        accounts.age(Tokens.hash(idle.cookie(Browser.SESSION)), Duration.ofMinutes(31), Duration.ZERO);
        assertEquals(302, idle.get("/account").statusCode());

        Browser old = signedIn("account-timeout");
        accounts.age(Tokens.hash(old.cookie(Browser.SESSION)), Duration.ZERO, Duration.ofHours(12));
        assertEquals(302, old.get("/account").statusCode());

        Browser active = signedIn("account-timeout");
        accounts.age(Tokens.hash(active.cookie(Browser.SESSION)), Duration.ofMinutes(29), Duration.ZERO);
        assertEquals(200, active.get("/account").statusCode());
    }

    @Test
    void membersMaySwitchTwoFactorOnAndOff() {
        long id = accounts.create("account-member-2fa", Role.MEMBER, false);
        Browser browser = signedIn("account-member-2fa");
        assertEquals(200, browser.get("/account/2fa").statusCode());
        String code = accounts.pendingSetupCode(Tokens.hash(browser.cookie(Browser.SESSION)), id);
        assertThat(browser.post("/account/2fa", "code", code).body().asString(), containsString("Recovery-Codes"));
        assertTrue(accounts.user(id).totpEnabled);

        browser.get("/account");
        assertThat(browser.post("/account/2fa/disable").body().asString(), containsString("ausgeschaltet"));
        assertFalse(accounts.user(id).totpEnabled);
    }

    @Test
    void staffCannotSwitchTwoFactorOff() {
        long id = accounts.create("account-staff-2fa", Role.AUTHOR, true);
        Browser browser = new Browser();
        browser.login("account-staff-2fa", Accounts.PASSWORD, null);
        browser.get("/login/2fa");
        browser.post("/login/2fa", "code", accounts.code(id));
        browser.get("/account");
        assertThat(browser.post("/account/2fa/disable").body().asString(), containsString("Pflicht"));
        assertTrue(accounts.user(id).totpEnabled);

        String codes = browser.post("/account/recovery-codes").body().asString();
        assertThat(codes, containsString("nx-recovery-codes"));
        assertEquals(1, accounts.events(id, "recovery_codes_regenerated"));
    }

    private Browser signedIn(String username) {
        Browser browser = new Browser();
        assertEquals(303, browser.login(username, Accounts.PASSWORD, null).statusCode());
        return browser;
    }

    private String createdName(String username) {
        accounts.create(username, Role.MEMBER, false);
        return username;
    }
}

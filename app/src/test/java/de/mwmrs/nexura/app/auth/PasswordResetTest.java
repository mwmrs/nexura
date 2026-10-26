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
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

/** Password reset by e-mail (SPEC §13.1). */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class PasswordResetTest {

    private static final String NEW_PASSWORD = "ein frisches langes passwort";

    @Inject
    Accounts accounts;

    @Inject
    MockMailbox mailbox;

    @Test
    void resetSetsANewPasswordAndEndsAllSessions() {
        long id = accounts.create("reset-user", Role.MEMBER, false);
        Browser signedIn = new Browser();
        signedIn.login("reset-user", Accounts.PASSWORD, null);

        Browser browser = new Browser();
        browser.get("/password-reset");
        ExtractableResponse<Response> sent = browser.post("/password-reset", "email", "RESET-USER@example.test");
        assertThat(sent.body().asString(), containsString("E-Mail unterwegs"));

        Mail mail = Mails.await(mailbox, "reset-user@example.test");
        String link = Mails.link(mail);
        assertTrue(link.startsWith("/password-reset/"), "link built from nexura.site.base-url");
        assertThat(mail.getText(), not(containsString(Accounts.PASSWORD)));

        // The token leaves the URL at once.
        ExtractableResponse<Response> moved = browser.get(link);
        assertEquals(303, moved.statusCode());
        assertThat(moved.header("Location"), containsString("/password-reset/new"));
        // Lax, so that the link also works when opened from a webmail on another site.
        String tokenCookie = moved.headers().getValues("Set-Cookie").stream()
                .filter(c -> c.startsWith("__Host-nexura-token=")).findFirst().orElseThrow();
        assertThat(tokenCookie, containsString("SameSite=Lax"));
        assertThat(tokenCookie, containsString("Max-Age=1800"));
        assertThat(tokenCookie, containsString("HttpOnly"));
        assertEquals(200, browser.get("/password-reset/new").statusCode());

        assertThat(browser.post("/password-reset/new", "password", "kurz", "repeat", "kurz").body().asString(),
                containsString("mindestens 12 Zeichen"));
        ExtractableResponse<Response> done = browser.post("/password-reset/new", "password", NEW_PASSWORD,
                "repeat", NEW_PASSWORD);
        assertThat(done.body().asString(), containsString("Passwort gespeichert"));
        assertNull(browser.cookie("__Host-nexura-token"));

        assertEquals(302, signedIn.get("/account").statusCode(), "all sessions ended");
        assertEquals(303, new Browser().login("reset-user", NEW_PASSWORD, null).statusCode());
        assertEquals(1, accounts.events(id, "password_reset_completed"));

        // The link works only once.
        Browser again = new Browser();
        again.get(link);
        assertEquals(410, again.get("/password-reset/new").statusCode());
    }

    @Test
    void unknownAddressesGetTheSameAnswer() {
        accounts.create("reset-known", Role.MEMBER, false);
        Browser known = new Browser();
        known.get("/password-reset");
        String knownPage = known.post("/password-reset", "email", "reset-known@example.test").body().asString();
        Browser unknown = new Browser();
        unknown.get("/password-reset");
        String unknownPage = unknown.post("/password-reset", "email", "reset-nobody@example.test").body().asString();

        assertEquals(knownPage, unknownPage);
        Mails.await(mailbox, "reset-known@example.test");
        assertTrue(Mails.none(mailbox, "reset-nobody@example.test"));
    }

    @Test
    void repeatedRequestsSendOnlyOneMail() {
        accounts.create("reset-bomb", Role.MEMBER, false);
        for (int i = 0; i < 3; i++) {
            Browser browser = new Browser();
            browser.get("/password-reset");
            browser.post("/password-reset", "email", "reset-bomb@example.test");
        }
        Mails.await(mailbox, "reset-bomb@example.test");
        Mails.none(mailbox, "-");
        assertEquals(1, mailbox.getMailsSentTo("reset-bomb@example.test").size());
    }

    @Test
    void invalidTokensAreRejected() {
        Browser browser = new Browser();
        browser.get("/password-reset/" + "A".repeat(43));
        assertEquals(410, browser.get("/password-reset/new").statusCode());
        assertEquals(410, new Browser().get("/password-reset/new").statusCode());
    }

    @Test
    void resetLiftsTheAccountLock() {
        long id = accounts.create("reset-locked", Role.MEMBER, false);
        for (int i = 0; i < 5; i++) {
            new Browser().login("reset-locked", "falsches passwort " + i, null);
        }
        Browser browser = new Browser();
        browser.get("/password-reset");
        browser.post("/password-reset", "email", "reset-locked@example.test");
        browser.get(Mails.link(Mails.await(mailbox, "reset-locked@example.test")));
        browser.get("/password-reset/new");
        browser.post("/password-reset/new", "password", NEW_PASSWORD, "repeat", NEW_PASSWORD);
        assertNull(accounts.user(id).lockedUntil);
        assertEquals(303, new Browser().login("reset-locked", NEW_PASSWORD, null).statusCode());
    }
}

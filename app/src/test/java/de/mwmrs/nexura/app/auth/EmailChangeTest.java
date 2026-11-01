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
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.time.Duration;
import org.junit.jupiter.api.Test;

/** Changing the own e-mail address on the account page (SPEC §13.3). */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class EmailChangeTest {

    private static final String SENT = "Wir haben dir einen Link an die neue Adresse geschickt.";

    @Inject
    Accounts accounts;

    @Inject
    MockMailbox mailbox;

    @Test
    void theNewAddressAppliesOnlyAfterConfirmingTheLinkSentToIt() {
        long id = accounts.create("mail-user", Role.MEMBER, false);
        String old = "mail-user@example.test";
        String fresh = "mail-user-neu@example.test";
        Browser browser = signedIn("mail-user");
        assertThat(browser.get("/account").body().asString(), containsString("action=\"/account/email\""));
        assertThat(browser.post("/account/email", "email", " " + fresh + " ").body().asString(),
                containsString(SENT));

        Mail mail = Mails.await(mailbox, fresh);
        String link = Mails.link(mail);
        assertTrue(link.startsWith("/account/email/"), "link built from nexura.site.base-url");
        assertEquals(old, accounts.user(id).email, "nothing changes before the confirmation");

        // A reset link sent to the old address before the change.
        Browser reset = new Browser();
        reset.get("/password-reset");
        reset.post("/password-reset", "email", old);
        String resetLink = Mails.link(Mails.await(mailbox, old, "Passwort zurücksetzen"));

        // Opened from a webmail: no session, and the GET (as by a mail scanner) changes nothing.
        Browser mailClient = new Browser();
        ExtractableResponse<Response> moved = mailClient.get(link);
        assertEquals(303, moved.statusCode());
        assertThat(moved.header("Location"), containsString("/account/email/confirm"));
        assertThat(moved.headers().getValues("Set-Cookie").stream()
                .filter(c -> c.startsWith("__Host-nexura-token=")).findFirst().orElseThrow(),
                containsString("SameSite=Lax"));
        assertThat(mailClient.get("/account/email/confirm").body().asString(), containsString("Adresse bestätigen"));
        assertEquals(old, accounts.user(id).email);

        ExtractableResponse<Response> done = mailClient.post("/account/email/confirm");
        assertEquals(200, done.statusCode());
        assertThat(done.body().asString(), containsString("E-Mail-Adresse geändert"));
        assertNull(mailClient.cookie("__Host-nexura-token"));
        assertEquals(fresh, accounts.user(id).email);
        assertEquals(1, accounts.user(id).version, "an open admin form must not write the old address back");
        assertEquals(1, accounts.events(id, "email_change_requested"));
        assertEquals(1, accounts.events(id, "email_changed"));

        Mail notice = Mails.await(mailbox, old, "E-Mail-Adresse geändert");
        assertThat(notice.getText(), not(containsString(fresh)));
        assertThat(browser.get("/account").body().asString(), containsString(fresh));

        // The link works only once, and links sent to the old address end.
        Browser again = new Browser();
        again.get(link);
        assertEquals(410, again.get("/account/email/confirm").statusCode());
        Browser resetAgain = new Browser();
        resetAgain.get(resetLink);
        assertEquals(410, resetAgain.get("/password-reset/new").statusCode());
    }

    @Test
    void requestingNeedsAFreshConfirmation() {
        long id = accounts.create("mail-reauth", Role.MEMBER, false);
        Browser browser = signedIn("mail-reauth");
        accounts.age(Tokens.hash(browser.cookie(Browser.SESSION)), Duration.ofMinutes(11), Duration.ZERO);
        String page = browser.get("/account").body().asString();
        assertThat(page, not(containsString("action=\"/account/email\"")));

        ExtractableResponse<Response> refused = browser.post("/account/email", "email", "mail-reauth-neu@example.test");
        assertEquals(303, refused.statusCode());
        assertThat(refused.header("Location"), containsString("/account/reauth"));
        assertTrue(Mails.none(mailbox, "mail-reauth-neu@example.test"));
        assertEquals(0, accounts.events(id, "email_change_requested"));
    }

    @Test
    void invalidAndUnchangedAddressesAreRejected() {
        accounts.create("mail-input", Role.MEMBER, false);
        Browser browser = signedIn("mail-input");
        browser.get("/account");
        assertThat(browser.post("/account/email", "email", "keine adresse").body().asString(),
                containsString("gültige E-Mail-Adresse"));
        assertThat(browser.post("/account/email", "email", "x".repeat(250) + "@a.de").body().asString(),
                containsString("gültige E-Mail-Adresse"));
        assertThat(browser.post("/account/email", "email", "MAIL-INPUT@example.test").body().asString(),
                containsString("bereits die Adresse"));
        assertThat(browser.post("/account/email", "email", "mail-input-neu@example.test", "csrf", "falsch")
                .body().asString(), not(containsString(SENT)));
    }

    @Test
    void anAddressOfAnotherAccountLooksTheSameButGetsNoMail() {
        accounts.create("mail-taken", Role.MEMBER, false);
        accounts.create("mail-owner", Role.MEMBER, false);
        accounts.create("mail-free", Role.MEMBER, false);
        Browser taken = signedIn("mail-taken");
        taken.get("/account");
        Browser free = signedIn("mail-free");
        free.get("/account");

        assertThat(taken.post("/account/email", "email", "MAIL-OWNER@example.test").body().asString(),
                containsString(SENT));
        assertThat(free.post("/account/email", "email", "mail-free-neu@example.test").body().asString(),
                containsString(SENT));
        Mails.await(mailbox, "mail-free-neu@example.test");
        assertTrue(Mails.none(mailbox, "MAIL-OWNER@example.test"));
        assertTrue(Mails.none(mailbox, "mail-owner@example.test"));

        // The pause between two requests applies to both alike.
        assertThat(taken.post("/account/email", "email", "mail-taken-2@example.test").body().asString(),
                containsString("Eben wurde schon ein Link verschickt"));
        assertThat(free.post("/account/email", "email", "mail-free-2@example.test").body().asString(),
                containsString("Eben wurde schon ein Link verschickt"));
    }

    @Test
    void anAddressTakenBeforeTheConfirmationIsNotApplied() {
        long id = accounts.create("mail-race", Role.MEMBER, false);
        Browser browser = signedIn("mail-race");
        browser.get("/account");
        browser.post("/account/email", "email", "mail-race-neu@example.test");
        String link = Mails.link(Mails.await(mailbox, "mail-race-neu@example.test"));
        accounts.create("mail-race-neu", Role.MEMBER, false);

        Browser mailClient = new Browser();
        mailClient.get(link);
        mailClient.get("/account/email/confirm");
        ExtractableResponse<Response> refused = mailClient.post("/account/email/confirm");
        assertEquals(409, refused.statusCode());
        assertThat(refused.body().asString(), containsString("von einem anderen Konto verwendet"));
        assertEquals("mail-race@example.test", accounts.user(id).email);
        assertEquals(0, accounts.events(id, "email_changed"));
    }

    @Test
    void invalidLinksAreRejected() {
        Browser browser = new Browser();
        browser.get("/account/email/" + "A".repeat(43));
        assertEquals(410, browser.get("/account/email/confirm").statusCode());
        assertEquals(410, new Browser().get("/account/email/confirm").statusCode());

        long id = accounts.create("mail-expired", Role.MEMBER, false);
        Browser user = signedIn("mail-expired");
        user.get("/account");
        user.post("/account/email", "email", "mail-expired-neu@example.test");
        String link = Mails.link(Mails.await(mailbox, "mail-expired-neu@example.test"));
        accounts.expireTokens(id);
        Browser late = new Browser();
        late.get(link);
        assertEquals(410, late.get("/account/email/confirm").statusCode());
        assertEquals("mail-expired@example.test", accounts.user(id).email);
    }

    private Browser signedIn(String username) {
        Browser browser = new Browser();
        assertEquals(303, browser.login(username, Accounts.PASSWORD, null).statusCode());
        return browser;
    }
}

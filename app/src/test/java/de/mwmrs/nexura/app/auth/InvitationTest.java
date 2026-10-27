package de.mwmrs.nexura.app.auth;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.app.testing.Accounts;
import de.mwmrs.nexura.app.testing.Browser;
import de.mwmrs.nexura.app.testing.Mails;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.auth.InvitationService;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Invitations and the bootstrap admin (SPEC §13.1). */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class InvitationTest {

    private static final String PASSWORD = "mein erstes langes passwort";

    @Inject
    InvitationService invitations;

    @Inject
    Accounts accounts;

    @Inject
    MockMailbox mailbox;

    @Test
    void invitedUserChoosesAPasswordAndThenSetsUp2fa() {
        long id = invitations.invite("Neue.Redakteurin@example.test", "Nora Neu", Role.EDITOR, null);
        Mail mail = Mails.await(mailbox, "Neue.Redakteurin@example.test");
        assertThat(mail.getSubject(), containsString("Einladung"));
        assertThat(mail.getText(), containsString("neue.redakteurin"));

        Browser browser = new Browser();
        browser.get(Mails.link(mail));
        ExtractableResponse<Response> form = browser.get("/invite/accept");
        assertEquals(200, form.statusCode());
        assertThat(form.body().asString(), containsString("Willkommen, Nora Neu!"));
        assertThat(browser.post("/invite/accept", "password", PASSWORD, "repeat", PASSWORD).body().asString(),
                containsString("Konto ist eingerichtet"));
        assertEquals(1, accounts.events(id, "invite_accepted"));

        ExtractableResponse<Response> login = new Browser().login("neue.redakteurin", PASSWORD, null);
        assertEquals("/login/2fa-setup", login.header("Location").replaceFirst("^https?://[^/]+", ""));

        // The link works only once.
        Browser again = new Browser();
        again.get(Mails.link(mail));
        assertEquals(410, again.get("/invite/accept").statusCode());
    }

    @Test
    void bootstrapDoesNothingWhileAnAdminCanSignIn() {
        // The seed admin has a password.
        invitations.bootstrapAdmin("bootstrap-ignored@example.test");
        assertTrue(Mails.none(mailbox, "bootstrap-ignored@example.test"));
        assertEquals(0, accounts.countByEmail("bootstrap-ignored@example.test"));
    }

    @Test
    void bootstrapInvitesTheFirstAdminOnce() {
        List<Long> admins = accounts.deactivateAdmins();
        try {
            invitations.bootstrapAdmin("bootstrap-first@example.test");
            Mail mail = Mails.await(mailbox, "bootstrap-first@example.test");
            assertThat(mail.getSubject(), containsString("Einladung"));
            assertEquals(1, accounts.countByEmail("bootstrap-first@example.test"));

            // A restart with the invitation still open sends nothing and creates nobody.
            mailbox.clear();
            invitations.bootstrapAdmin("bootstrap-first@example.test");
            assertTrue(Mails.none(mailbox, "bootstrap-first@example.test"));
            assertEquals(1, accounts.countByEmail("bootstrap-first@example.test"));

            Browser browser = new Browser();
            browser.get(Mails.link(mail));
            browser.get("/invite/accept");
            browser.post("/invite/accept", "password", PASSWORD, "repeat", PASSWORD);
            ExtractableResponse<Response> login = new Browser().login("bootstrap-first", PASSWORD, null);
            assertEquals("/login/2fa-setup", login.header("Location").replaceFirst("^https?://[^/]+", ""));
        } finally {
            accounts.activate(admins);
        }
    }
}

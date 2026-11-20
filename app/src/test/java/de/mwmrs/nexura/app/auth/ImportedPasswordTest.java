package de.mwmrs.nexura.app.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.app.testing.Accounts;
import de.mwmrs.nexura.app.testing.Browser;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.auth.Tokens;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import de.mwmrs.nexura.core.user.AppUser;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.net.URI;
import org.junit.jupiter.api.Test;

/**
 * Login with password hashes imported from WordPress (SPEC §13.5). The hashes come from
 * LegacyPasswordsTest (computed by WordPress' own code).
 */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class ImportedPasswordTest {

    private static final String PHPASS = "$P$BtVqxqaALUJgGjLY0lRhu9yuucOdWV/";
    private static final String WP_BCRYPT = "$wp$2y$05$vv14fa.Nirq4wqZYfl.6xeDnAvH0cIM7tsDzKX4DPDFzTiOEo59tm";
    private static final String NEW_PASSWORD = "ganz neues und langes passwort";

    @Inject
    Accounts accounts;

    @Test
    void importedStaffChangesPasswordAndSetsUpTwoFactor() {
        long id = accounts.createImported("imported-editor", Role.EDITOR, PHPASS, "wp_phpass");
        Browser browser = new Browser();

        ExtractableResponse<Response> login = browser.login("imported-editor", "korrekt Pferd Batterie", "/ueber-uns");
        assertEquals(303, login.statusCode());
        assertEquals("/login/password?next=%2Fueber-uns", path(login.header("Location")));
        AppUser rehashed = accounts.user(id);
        assertEquals("argon2id", rehashed.passwordScheme);
        assertTrue(rehashed.passwordHash.startsWith("$argon2id$"));

        // Nothing but the password step until a new password is set.
        assertEquals("/login/password", path(browser.get("/account").header("Location")));
        assertEquals(200, browser.get("/login/password?next=%2Fueber-uns").statusCode());
        ExtractableResponse<Response> changed = browser.post("/login/password", "password", NEW_PASSWORD,
                "repeat", NEW_PASSWORD, "next", "/ueber-uns");
        assertEquals(303, changed.statusCode());
        assertEquals("/login/2fa-setup?next=%2Fueber-uns", path(changed.header("Location")));
        assertFalse(accounts.user(id).mustChangePassword);

        assertEquals(200, browser.get("/login/2fa-setup?next=%2Fueber-uns").statusCode());
        String code = accounts.pendingSetupCode(Tokens.hash(browser.cookie(Browser.SESSION)), id);
        assertEquals(200, browser.post("/login/2fa-setup", "code", code, "next", "/ueber-uns").statusCode());
        assertTrue(accounts.user(id).totpEnabled);

        // The old password is gone, the new one works with the second factor.
        assertEquals(200, new Browser().login("imported-editor", "korrekt Pferd Batterie", null).statusCode());
        assertEquals("/login/2fa",
                path(new Browser().login("imported-editor", NEW_PASSWORD, null).header("Location")));
    }

    @Test
    void importedMemberKeepsTheOldPassword() {
        long id = accounts.createImported("imported-member", Role.MEMBER, WP_BCRYPT, "wp_bcrypt");

        assertEquals(200, new Browser().login("imported-member", "Grüße aus Köln", null).statusCode());
        assertEquals("wp_bcrypt", accounts.user(id).passwordScheme);

        ExtractableResponse<Response> login = new Browser().login("imported-member", "Grüße aus Köln ß€", null);
        assertEquals(303, login.statusCode());
        assertEquals("/", path(login.header("Location")));
        assertEquals("argon2id", accounts.user(id).passwordScheme);
        // Second login against the new Argon2id hash.
        assertEquals(303, new Browser().login("imported-member", "Grüße aus Köln ß€", null).statusCode());
    }

    @Test
    void hashOnlyMatchesUnderItsOwnScheme() {
        accounts.createImported("imported-md5", Role.MEMBER, "bbde52ddfc21d0fc2d808b6fa226d86c", "wp_md5");
        assertEquals(303, new Browser().login("imported-md5", "altes Passwort", null).statusCode());
        // The phpass hash stored as MD5 by mistake does not match anything.
        accounts.createImported("imported-mixed", Role.MEMBER, PHPASS, "wp_md5");
        assertEquals(200, new Browser().login("imported-mixed", "korrekt Pferd Batterie", null).statusCode());
    }

    private static String path(String location) {
        URI uri = URI.create(location);
        return uri.getRawQuery() == null ? uri.getRawPath() : uri.getRawPath() + "?" + uri.getRawQuery();
    }
}

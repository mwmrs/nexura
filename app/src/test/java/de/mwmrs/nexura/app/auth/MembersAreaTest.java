package de.mwmrs.nexura.app.auth;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;

import de.mwmrs.nexura.app.testing.Browser;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.content.ContentLookup;
import de.mwmrs.nexura.core.content.ContentService;
import de.mwmrs.nexura.core.link.Permalinks;
import de.mwmrs.nexura.core.setting.SettingsService;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Acceptance of M2 (SPEC §19): members sign in for real (seed accounts, dev password) and see
 * exactly the content released to them; guests come back to the page after login.
 */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class MembersAreaTest {

    private static final String DEV_PASSWORD = "nexura-dev-passwort";

    @Inject
    ContentService contentService;

    @Inject
    SettingsService settingsService;

    @Test
    void guestsReturnToTheMembersPageAfterLogin() {
        Browser browser = new Browser();
        ExtractableResponse<Response> redirect = browser.get("/mitglieder");
        assertEquals(302, redirect.statusCode());
        assertThat(redirect.header("Location"), containsString("/login?next=%2Fmitglieder"));

        ExtractableResponse<Response> login = browser.login("mitglied", DEV_PASSWORD, "/mitglieder");
        assertEquals("/mitglieder", login.header("Location").replaceFirst("^https?://[^/]+", ""));
        ExtractableResponse<Response> page = browser.get("/mitglieder");
        assertEquals(200, page.statusCode());
        assertEquals("private, no-store", page.header("Cache-Control"));
    }

    @Test
    void memberSeesMembersContentButNotRestrictedContentOfOthers() {
        Browser member = new Browser();
        assertEquals(303, member.login("mitglied", DEV_PASSWORD, null).statusCode());

        assertThat(member.get("/").body().asString(), containsString("nx-template-front-page-members"));
        assertEquals(200, member.get(post("neuigkeiten-fuer-mitglieder")).statusCode());
        assertEquals(404, member.get(post("interne-planung")).statusCode());
        assertEquals(404, member.get("/vorstand").statusCode());
        assertThat(member.get("/").body().asString(), containsString("Mein Konto"));
    }

    @Test
    void groupMemberSeesContentReleasedToTheGroup() {
        Browser team = new Browser();
        assertEquals(303, team.login("team", DEV_PASSWORD, null).statusCode());
        assertEquals(200, team.get(post("interne-planung")).statusCode());
        assertEquals(404, team.get("/vorstand").statusCode());
    }

    @Test
    void afterLogoutTheMembersContentIsGoneAgain() {
        Browser member = new Browser();
        member.login("mitglied", DEV_PASSWORD, null);
        member.get("/account");
        member.post("/logout");
        assertEquals(302, member.get(post("neuigkeiten-fuer-mitglieder")).statusCode());
        assertThat(member.get("/").body().asString(), containsString("Anmelden"));
    }

    private String post(String slug) {
        Viewer admin = new Viewer(-1L, Role.ADMIN, "test", Set.of());
        ContentLookup.Found found = (ContentLookup.Found) contentService.findPost(admin, slug);
        return Permalinks.post(found.content(), settingsService.site());
    }
}

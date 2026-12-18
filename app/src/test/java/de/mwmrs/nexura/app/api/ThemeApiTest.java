package de.mwmrs.nexura.app.api;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.app.testing.Accounts;
import de.mwmrs.nexura.app.testing.Browser;
import de.mwmrs.nexura.app.testing.Fixtures;
import de.mwmrs.nexura.app.testing.Themes;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.auth.Tokens;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.path.json.JsonPath;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** {@code /api/v1/themes}: choosing the theme and its settings, for admins (SPEC §10.4, §14). */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class ThemeApiTest {

    private static final String P = "themeapi-";
    private static final String THEMES = "/api/v1/themes";
    private static final String ACTIVE = THEMES + "/active";
    private static final String PLAIN_SETTINGS = THEMES + "/plain/settings";

    @Inject
    Accounts accounts;

    @Inject
    Themes themes;

    @Inject
    Fixtures fixtures;

    private static long adminId;
    private static Browser admin;

    @BeforeEach
    void signIn() {
        if (admin == null) {
            adminId = accounts.create(P + "admin", Role.ADMIN, true);
            admin = accounts.signedIn(P + "admin", adminId);
        }
    }

    @AfterEach
    void restore() {
        themes.reset();
    }

    @Test
    void staffSeesTheLayoutsAndMenuLocationsOfTheActiveTheme() {
        long contributor = accounts.create(P + "contributor", Role.CONTRIBUTOR, true);
        JsonPath theme = accounts.signedIn(P + "contributor", contributor).get(ACTIVE).jsonPath();
        assertEquals("default", theme.getString("name"));
        assertEquals(List.of("wide-hero", "no-sidebar"), theme.getList("postLayouts.name"));
        assertEquals(List.of("Großes Titelbild", "Ohne Seitenleiste"), theme.getList("postLayouts.label"));
        assertEquals(List.of("landing"), theme.getList("pageLayouts.name"));
        assertEquals(List.of("primary", "footer", "social"), theme.getList("menuLocations.name"));
        assertEquals(List.of("Hauptmenü", "Fußzeile", "Social Media"), theme.getList("menuLocations.label"));

        long member = accounts.create(P + "member", Role.MEMBER, true);
        assertEquals(403, accounts.signedIn(P + "member", member).get(ACTIVE).statusCode());

        // After switching, the editor offers the layouts of the new theme.
        themes.activate("plain");
        theme = accounts.signedIn(P + "contributor", contributor).get(ACTIVE).jsonPath();
        assertEquals(List.of("full-width"), theme.getList("postLayouts.name"));
        assertEquals(List.of("narrow"), theme.getList("pageLayouts.name"));
    }

    @Test
    void adminsSeeBuiltInAndInstalledThemes() {
        ExtractableResponse<Response> list = admin.get(THEMES);
        assertEquals(200, list.statusCode());
        assertEquals(List.of("default", "magazin", "plain"), list.jsonPath().getList("items.name"));
        assertEquals(List.of(true, false, false), list.jsonPath().getList("items.active"));
        assertEquals(List.of(true, false, false), list.jsonPath().getList("items.builtIn"));
        assertEquals("Nexura Plain", list.jsonPath().getString("items[2].title"));
        assertEquals("1.5.5", list.jsonPath().getString("items[2].themeVersion"));
        assertEquals("green", list.jsonPath().getString("items[2].settings.accent"));
        assertEquals(List.of("blue", "green", "red"),
                list.jsonPath().getList("items[2].settingsSchema.properties.accent.enum"));
        assertEquals(List.of(), list.jsonPath().getList("items[2].errors"));
        assertEquals(List.of(), list.jsonPath().getList("items[1].errors"));

        ExtractableResponse<Response> plain = admin.get(THEMES + "/plain");
        assertEquals(200, plain.statusCode());
        assertEquals("\"0\"", plain.header("ETag"));
        assertEquals(404, admin.get(THEMES + "/missing").statusCode());
        // Test fixtures on the classpath can be looked at, with their errors.
        ExtractableResponse<Response> broken = admin.get(THEMES + "/broken-noindex");
        assertEquals(200, broken.statusCode());
        assertTrue(broken.jsonPath().getList("errors").contains("templates/index.html is missing"));
    }

    @Test
    void onlyAdminsManageThemes() {
        long editorId = accounts.create(P + "editor", Role.EDITOR, true);
        Browser editor = accounts.signedIn(P + "editor", editorId);
        assertEquals(403, editor.get(THEMES).statusCode());
        assertEquals(403, editor.get(THEMES + "/plain").statusCode());
        assertEquals(403, editor.api("PUT", ACTIVE, Map.of("name", "plain"), null).statusCode());
        assertEquals(403, editor.api("PUT", PLAIN_SETTINGS, Map.of("settings", Map.of()), "\"0\"").statusCode());
        // The editor needs the layouts of the active theme.
        ExtractableResponse<Response> active = editor.get(ACTIVE);
        assertEquals(200, active.statusCode());
        assertEquals("default", active.jsonPath().getString("name"));
    }

    /** A new installation has no setting {@code theme.active}; only the seed data brings one. */
    @Test
    void theFirstActivationOfANewInstallationCreatesTheSetting() {
        fixtures.sql("DELETE FROM setting WHERE key = 'theme.active'");
        long id = accounts.create(P + "first", Role.ADMIN, true);
        Browser first = accounts.signedIn(P + "first", id);
        ExtractableResponse<Response> activated = first.api("PUT", ACTIVE, Map.of("name", "plain"), null);
        assertEquals(200, activated.statusCode(), activated.asString());
        assertEquals("plain", first.get(ACTIVE).jsonPath().getString("name"));
        assertEquals(1, accounts.events(id, "theme_activated"));
    }

    @Test
    void activatingNeedsAFreshConfirmation() {
        long staleId = accounts.create(P + "stale-admin", Role.ADMIN, true);
        Browser stale = accounts.signedIn(P + "stale-admin", staleId);
        accounts.age(Tokens.hash(stale.cookie(Browser.SESSION)), Duration.ofMinutes(11), Duration.ZERO);

        ExtractableResponse<Response> refused = stale.api("PUT", ACTIVE, Map.of("name", "plain"), null);
        assertEquals(403, refused.statusCode());
        assertEquals("urn:nexura:problem:reauth-required", refused.jsonPath().getString("type"));
        // Settings alone need no confirmation.
        assertEquals(200, stale.api("PUT", PLAIN_SETTINGS, Map.of("settings", Map.of("accent", "blue")), "\"0\"")
                .statusCode());

        long activatorId = accounts.create(P + "activator", Role.ADMIN, true);
        Browser activator = accounts.signedIn(P + "activator", activatorId);
        ExtractableResponse<Response> activated = activator.api("PUT", ACTIVE, Map.of("name", "plain"), null);
        assertEquals(200, activated.statusCode());
        assertTrue(activated.jsonPath().getBoolean("active"));
        assertEquals("blue", activated.jsonPath().getString("settings.accent"));
        assertEquals(1, accounts.events(activatorId, "theme_activated"));

        assertEquals("plain", admin.get(ACTIVE).jsonPath().getString("name"));
        assertEquals(List.of(false, false, true), admin.get(THEMES).jsonPath().getList("items.active"));
        given().get("/").then().statusCode(200).body(containsString("class=\"plain accent-blue"));

        // Activating the active theme again changes nothing.
        assertEquals(200, activator.api("PUT", ACTIVE, Map.of("name", "plain"), null).statusCode());
        assertEquals(1, accounts.events(activatorId, "theme_activated"));
    }

    @Test
    void unknownAndInvalidThemesAreRefused() {
        assertEquals(404, admin.api("PUT", ACTIVE, Map.of("name", "missing"), null).statusCode());
        assertEquals(404, admin.api("PUT", ACTIVE, Map.of("name", "../plain"), null).statusCode());
        ExtractableResponse<Response> invalid = admin.api("PUT", ACTIVE, Map.of("name", "broken-noindex"), null);
        assertEquals(422, invalid.statusCode());
        assertEquals("name", invalid.jsonPath().getString("errors[0].field"));
        assertEquals(422, admin.api("PUT", ACTIVE, Map.of(), null).statusCode());
        assertEquals("default", admin.get(ACTIVE).jsonPath().getString("name"));
    }

    @Test
    void settingsAreValidatedAuditedAndRendered() {
        themes.activate("plain");
        given().get("/").then().statusCode(200).body(containsString("class=\"plain accent-green"));

        ExtractableResponse<Response> invalid = admin.api("PUT", PLAIN_SETTINGS,
                Map.of("settings", Map.of("accent", "pink", "other", 1)), "\"0\"");
        assertEquals(422, invalid.statusCode());
        List<String> fields = invalid.jsonPath().getList("errors.field");
        assertTrue(fields.contains("settings.accent"), fields.toString());
        assertTrue(fields.contains("settings.other"), fields.toString());

        assertEquals(428, admin.api("PUT", PLAIN_SETTINGS, Map.of("settings", Map.of()), null).statusCode());
        ExtractableResponse<Response> saved = admin.api("PUT", PLAIN_SETTINGS,
                Map.of("settings", Map.of("accent", "red", "showExcerpts", false)), "\"0\"");
        assertEquals(200, saved.statusCode());
        assertEquals("\"1\"", saved.header("ETag"));
        assertEquals("red", saved.jsonPath().getString("settings.accent"));
        assertFalse(saved.jsonPath().getBoolean("settings.showExcerpts"));
        assertEquals(1, accounts.events(adminId, "theme_settings_changed"));
        given().get("/").then().statusCode(200).body(containsString("class=\"plain accent-red"));

        assertEquals(409, admin.api("PUT", PLAIN_SETTINGS, Map.of("settings", Map.of()), "\"0\"").statusCode());
        // Unchanged settings keep the version.
        assertEquals("\"1\"", admin.api("PUT", PLAIN_SETTINGS,
                Map.of("settings", Map.of("accent", "red", "showExcerpts", false)), "\"1\"").header("ETag"));
        assertEquals(1, accounts.events(adminId, "theme_settings_changed"));
    }
}

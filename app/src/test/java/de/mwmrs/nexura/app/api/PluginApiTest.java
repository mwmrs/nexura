package de.mwmrs.nexura.app.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.app.testing.Accounts;
import de.mwmrs.nexura.app.testing.Browser;
import de.mwmrs.nexura.app.testing.Plugins;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.auth.Tokens;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** {@code /api/v1/plugins}: plugin management for admins (SPEC §12, §14). */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class PluginApiTest {

    private static final String P = "papi-";
    private static final String PLUGINS = "/api/v1/plugins";
    private static final String FIXTURE = PLUGINS + "/fixture";
    private static final String PING = FIXTURE + "/ping";

    @Inject
    Accounts accounts;

    @Inject
    Plugins plugins;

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
        plugins.reset("fixture");
    }

    @Test
    void adminsSeeAllPlugins() {
        ExtractableResponse<Response> list = admin.get(PLUGINS);
        assertEquals(200, list.statusCode());
        assertEquals(List.of("comments", "fixture", "liveblog", "reading-time"), list.jsonPath().getList("items.id"));
        assertEquals(200, list.jsonPath().getInt("items[3].settings.wordsPerMinute"));
        assertEquals("integer", list.jsonPath().getString("items[3].settingsSchema.properties.wordsPerMinute.type"));
        assertEquals("1.0.0", list.jsonPath().getString("items[3].pluginVersion"));

        ExtractableResponse<Response> fixture = admin.get(FIXTURE);
        assertEquals(200, fixture.statusCode());
        assertEquals("\"" + fixture.jsonPath().getLong("version") + "\"", fixture.header("ETag"));
        assertEquals(404, admin.get(PLUGINS + "/missing").statusCode());
    }

    @Test
    void onlyAdminsManagePlugins() {
        long editorId = accounts.create(P + "editor", Role.EDITOR, true);
        Browser editor = accounts.signedIn(P + "editor", editorId);
        assertEquals(403, editor.get(PLUGINS).statusCode());
        assertEquals(403, editor.get(FIXTURE).statusCode());
        assertEquals(403, editor.api("PUT", FIXTURE, Map.of("enabled", false, "settings", Map.of()), "\"0\"")
                .statusCode());
        // The plugin's own endpoint has its own rules.
        assertEquals(200, editor.get(PING).statusCode());
    }

    @Test
    void settingsAreValidatedAndAudited() {
        String version = admin.get(FIXTURE).header("ETag");
        ExtractableResponse<Response> invalid = admin.api("PUT", FIXTURE,
                Map.of("enabled", true, "settings", Map.of("message", "x".repeat(41), "other", 1)), version);
        assertEquals(422, invalid.statusCode());
        List<String> fields = invalid.jsonPath().getList("errors.field");
        assertTrue(fields.contains("settings.message"), fields.toString());
        assertTrue(fields.contains("settings.other"), fields.toString());

        ExtractableResponse<Response> saved = admin.api("PUT", FIXTURE,
                Map.of("enabled", true, "settings", Map.of("message", "Servus")), version);
        assertEquals(200, saved.statusCode());
        assertEquals("Servus", saved.jsonPath().getString("settings.message"));
        assertEquals(false, saved.jsonPath().getBoolean("settings.loud"));
        assertEquals(1, accounts.events(adminId, "plugin_settings_changed"));

        assertEquals(409, admin.api("PUT", FIXTURE, Map.of("enabled", true, "settings", Map.of()), version)
                .statusCode());
        assertEquals(428, admin.api("PUT", FIXTURE, Map.of("enabled", true, "settings", Map.of()), null)
                .statusCode());
    }

    @Test
    void disablingNeedsAFreshConfirmationAndClosesTheEndpoints() {
        long id = accounts.create(P + "stale-admin", Role.ADMIN, true);
        Browser stale = accounts.signedIn(P + "stale-admin", id);
        accounts.age(Tokens.hash(stale.cookie(Browser.SESSION)), Duration.ofMinutes(11), Duration.ZERO);
        String version = stale.get(FIXTURE).header("ETag");

        ExtractableResponse<Response> refused = stale.api("PUT", FIXTURE,
                Map.of("enabled", false, "settings", Map.of()), version);
        assertEquals(403, refused.statusCode());
        assertEquals("urn:nexura:problem:reauth-required", refused.jsonPath().getString("type"));
        // Settings alone need no confirmation.
        ExtractableResponse<Response> settings = stale.api("PUT", FIXTURE,
                Map.of("enabled", true, "settings", Map.of("loud", true)), version);
        assertEquals(200, settings.statusCode());

        long togglerId = accounts.create(P + "toggler", Role.ADMIN, true);
        Browser toggler = accounts.signedIn(P + "toggler", togglerId);
        assertEquals(200, admin.get(PING).statusCode());
        ExtractableResponse<Response> disabled = toggler.api("PUT", FIXTURE,
                Map.of("enabled", false, "settings", Map.of("loud", true)), settings.header("ETag"));
        assertEquals(200, disabled.statusCode());
        assertFalse(disabled.jsonPath().getBoolean("enabled"));
        assertEquals(1, accounts.events(togglerId, "plugin_disabled"));
        assertEquals(0, accounts.events(togglerId, "plugin_settings_changed"));

        assertEquals(404, admin.get(PING).statusCode());
        assertEquals(200, admin.get(FIXTURE).statusCode());

        ExtractableResponse<Response> enabled = toggler.api("PUT", FIXTURE,
                Map.of("enabled", true, "settings", Map.of("loud", true)), disabled.header("ETag"));
        assertEquals(200, enabled.statusCode());
        assertEquals(1, accounts.events(togglerId, "plugin_enabled"));
        ExtractableResponse<Response> ping = admin.get(PING);
        assertEquals(200, ping.statusCode());
        assertTrue(ping.jsonPath().getBoolean("pong"));
    }
}

package de.mwmrs.nexura.app.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import de.mwmrs.nexura.app.testing.Accounts;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.path.json.JsonPath;
import jakarta.inject.Inject;
import java.util.List;
import org.junit.jupiter.api.Test;

/** {@code /api/v1/themes/active}: the layout variants for the editor (SPEC §10.6, §15). */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class ThemeApiTest {

    private static final String P = "themeapi-";

    @Inject
    Accounts accounts;

    @Test
    void staffSeesTheLayoutsAndMenuLocationsOfTheActiveTheme() {
        long contributor = accounts.create(P + "contributor", Role.CONTRIBUTOR, true);
        JsonPath theme = accounts.signedIn(P + "contributor", contributor).get("/api/v1/themes/active").jsonPath();
        assertEquals("default", theme.getString("name"));
        assertEquals(List.of("wide-hero", "no-sidebar"), theme.getList("postLayouts.name"));
        assertEquals(List.of("Großes Titelbild", "Ohne Seitenleiste"), theme.getList("postLayouts.label"));
        assertEquals(List.of("landing"), theme.getList("pageLayouts.name"));
        assertEquals(List.of("primary", "footer"), theme.getList("menuLocations.name"));
        assertEquals(List.of("Hauptmenü", "Fußzeile"), theme.getList("menuLocations.label"));

        long member = accounts.create(P + "member", Role.MEMBER, true);
        assertEquals(403, accounts.signedIn(P + "member", member).get("/api/v1/themes/active").statusCode());
    }
}

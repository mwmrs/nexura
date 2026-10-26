package de.mwmrs.nexura.app.site;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.core.testing.PostgresTestResource;
import de.mwmrs.nexura.core.theme.Theme;
import de.mwmrs.nexura.core.theme.ThemeException;
import de.mwmrs.nexura.core.theme.ThemeRegistry;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** theme.json is validated completely; invalid widget presets stop the application (SPEC §10.6). */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class ThemeValidationTest {

    @Inject
    ThemeRegistry themes;

    @Test
    void defaultThemeIsValid() {
        Theme theme = themes.load("default");
        assertEquals(Set.of("wide-hero", "no-sidebar"), theme.layoutsFor("post"));
        assertEquals(Set.of("landing"), theme.layoutsFor("page"));
        assertEquals(3, theme.widgets().get("sidebar").size());
        assertEquals(true, theme.settings().get("showAuthorBox"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "broken-type     | unknown widget type 'evil'",
            "broken-settings | settings.count: must be at most 24",
            "broken-region   | defaultWidgets.nowhere: region is not declared",
            "broken-menu     | unknown menu location secret",
            "broken-display  | display: must be all, guests or members",
            "broken-layout   | template single-layout-hero.html is missing",
            "broken-schema   | unsupported type object",
            "broken-noindex  | templates/index.html is missing"})
    void invalidThemesAreRejected(String theme, String error) {
        ThemeException e = assertThrows(ThemeException.class, () -> themes.load(theme));
        assertTrue(e.getMessage().contains(error), e.getMessage());
    }
}

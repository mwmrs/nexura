package de.mwmrs.nexura.app.site;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.core.testing.PostgresTestResource;
import de.mwmrs.nexura.core.theme.Theme;
import de.mwmrs.nexura.core.theme.ThemeException;
import de.mwmrs.nexura.core.theme.ThemeRegistry;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.util.List;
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

    @Test
    void installedThemeWithoutTailwindIsValid() {
        assertEquals(List.of("default", "magazin", "plain"), themes.names());
        Theme theme = themes.load("plain");
        assertTrue(theme.files().installed());
        assertEquals(Set.of("full-width"), theme.layoutsFor("post"));
        assertEquals(Set.of("narrow"), theme.layoutsFor("page"));
        assertEquals(Set.of("masthead", "aside", "colophon", "front-page", "front-page-members"),
                theme.regions().keySet());
        assertEquals("green", theme.settings().get("accent"));
        assertEquals("css/plain.css", theme.stylesheet());
    }

    @Test
    void magazinThemeIsValid() {
        Theme theme = themes.load("magazin");
        assertTrue(theme.files().installed());
        assertEquals(Set.of("full-width"), theme.layoutsFor("post"));
        assertEquals(Set.of("full-width"), theme.layoutsFor("page"));
        assertEquals(Set.of("ticker", "header", "lead", "front-page", "front-page-members", "sidebar", "footer"),
                theme.regions().keySet());
        assertEquals("red", theme.settings().get("accent"));
        assertEquals("css/magazin.css", theme.stylesheet());
        // Its own display styles (widgetStyles) are accepted beside the built-in ones.
        assertEquals(List.of("focus", "cards"), theme.widgets().get("front-page").stream()
                .map(widget -> widget.settings().get("style")).toList());
    }

    @Test
    void unknownThemesAreReported() {
        assertFalse(themes.exists("missing"));
        assertFalse(themes.exists("active"));
        ThemeException e = assertThrows(ThemeException.class, () -> themes.load("missing"));
        assertEquals(List.of("theme.json not found"), e.errors());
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
            "broken-noindex  | templates/index.html is missing",
            "broken-style    | defaultWidgets.sidebar[1].settings.style: 'carousel' is neither built in nor declared",
            "broken-styles   | widgetStyles.recent-posts: invalid style name \"Big Story\"",
            "broken-styles   | widgetStyles.slider: unknown widget type",
            "broken-sources  | defaultWidgets.sidebar[0].settings.format: unknown content format: gossip",
            "broken-sources  | defaultWidgets.sidebar[1].settingsFrom.style: cannot come from a theme setting",
            "broken-sources  | defaultWidgets.sidebar[2].settingsFrom.tag: 'missing' is not a string setting",
            "broken-sources  | defaultWidgets.sidebar[3].settingsFrom.tag: 'long' needs a maxLength of at most 200",
            "broken-sources  | defaultWidgets.sidebar[4].settingsFrom: must be an object"})
    void invalidThemesAreRejected(String theme, String error) {
        ThemeException e = assertThrows(ThemeException.class, () -> themes.load(theme));
        assertTrue(e.getMessage().contains(error), e.getMessage());
    }
}

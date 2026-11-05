package de.mwmrs.nexura.core.theme;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The themes that can be activated: built-in ones and folders with a theme.json (SPEC §10.4). */
class ThemeCatalogTest {

    @TempDir
    Path dir;

    @Test
    void listsInstalledThemesAfterTheBuiltInOnes() throws IOException {
        theme("zeta");
        theme("alpha");
        theme("Bad_Name");
        theme("active");
        Files.createDirectories(dir.resolve("empty"));
        Files.writeString(dir.resolve("file.json"), "{}");

        ThemeCatalog catalog = new ThemeCatalog(Optional.of(dir));
        assertEquals(List.of("default", "alpha", "zeta"), catalog.names());
        assertTrue(catalog.locate("alpha").orElseThrow().installed());
        assertFalse(catalog.locate("empty").isPresent());
        assertFalse(catalog.locate("active").isPresent());
        assertFalse(catalog.locate("../alpha").isPresent());
        assertFalse(catalog.locate(null).isPresent());
    }

    @Test
    void builtInThemesWin() throws IOException {
        theme("default");
        ThemeCatalog catalog = new ThemeCatalog(Optional.of(dir));
        assertEquals(List.of("default"), catalog.names());
        // The default theme itself is not on this module's classpath.
        assertTrue(catalog.locate("default").stream().noneMatch(ThemeFiles::installed));
    }

    @Test
    void worksWithoutTheFolder() {
        ThemeCatalog catalog = new ThemeCatalog(Optional.of(dir.resolve("missing")));
        assertEquals(List.of("default"), catalog.names());
        assertFalse(catalog.locate("alpha").isPresent());
    }

    private void theme(String name) throws IOException {
        Path folder = Files.createDirectories(dir.resolve(name));
        Files.writeString(folder.resolve("theme.json"), "{\"name\": \"" + name + "\"}");
    }
}

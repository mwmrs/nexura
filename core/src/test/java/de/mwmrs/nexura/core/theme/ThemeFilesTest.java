package de.mwmrs.nexura.core.theme;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Files of an installed theme: only regular files inside the theme folder (SPEC §10.4). */
class ThemeFilesTest {

    @TempDir
    Path dir;

    private Path theme;
    private ThemeFiles files;

    @BeforeEach
    void setUp() throws IOException {
        theme = Files.createDirectories(dir.resolve("plain"));
        Files.createDirectories(theme.resolve("templates"));
        Files.writeString(theme.resolve("templates/index.html"), "<p>Hallo</p>");
        files = ThemeFiles.directory(theme);
    }

    @Test
    void readsFilesBelowTheRoot() {
        assertTrue(files.installed());
        assertEquals(Optional.of("<p>Hallo</p>"), files.read("templates/index.html"));
        assertTrue(files.exists("templates/index.html"));
        assertFalse(files.exists("templates/missing.html"));
        assertFalse(files.exists("templates"));
    }

    @Test
    void rejectsUnsafePaths() throws IOException {
        Files.writeString(dir.resolve("secret.txt"), "geheim");
        Files.writeString(theme.resolve(".hidden"), "x");
        assertFalse(files.exists("../secret.txt"));
        assertFalse(files.exists("templates/../../secret.txt"));
        assertFalse(files.exists(".hidden"));
        assertFalse(files.exists("/etc/passwd"));
        assertFalse(files.exists(""));
    }

    @Test
    void ignoresSymbolicLinksOutOfTheTheme() throws IOException {
        Path secret = Files.writeString(dir.resolve("secret.txt"), "geheim");
        Files.createSymbolicLink(theme.resolve("templates/leak.html"), secret);
        Files.createSymbolicLink(theme.resolve("outside"), dir);
        Files.createSymbolicLink(theme.resolve("templates/inside.html"), theme.resolve("templates/index.html"));

        assertFalse(files.exists("templates/leak.html"));
        assertFalse(files.exists("outside/secret.txt"));
        assertEquals(Optional.of("<p>Hallo</p>"), files.read("templates/inside.html"));
    }

    @Test
    void refusesOversizedTextFiles() throws IOException {
        Files.write(theme.resolve("templates/huge.html"), new byte[ThemeFiles.MAX_TEXT_BYTES + 1]);
        assertThrows(IllegalArgumentException.class, () -> files.read("templates/huge.html"));
    }

    @Test
    void missingFolderHasNoFiles() {
        assertFalse(ThemeFiles.directory(dir.resolve("gone")).exists("theme.json"));
    }
}

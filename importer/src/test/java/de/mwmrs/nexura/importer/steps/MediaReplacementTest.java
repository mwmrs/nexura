package de.mwmrs.nexura.importer.steps;

import static org.junit.jupiter.api.Assertions.assertEquals;

import de.mwmrs.nexura.core.media.UnusableFileException.Reason;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Converted files in {@code --wp-replacements-dir} take the place of the old site's files. */
class MediaReplacementTest {

    @TempDir
    Path temp;

    @Test
    void findsConvertedImagesUnderTheOldPathWithAppendedExtension() throws IOException {
        Path dir = temp.toRealPath();
        Path jpeg = write(dir.resolve("wp-content/uploads/2025/01/handy.heic.jpg"));
        Path scaled = write(dir.resolve("wp-content/uploads/2022/07/riesig.jpg.jpg"));

        assertEquals(Optional.of(jpeg), MediaStep.replacement(Optional.of(dir), "/wp-content/uploads/2025/01/handy.heic"));
        assertEquals(Optional.of(scaled), MediaStep.replacement(Optional.of(dir), "/wp-content/uploads/2022/07/riesig.jpg"));
        assertEquals(Optional.empty(), MediaStep.replacement(Optional.of(dir), "/wp-content/uploads/2025/01/anders.avif"));
        assertEquals(Optional.empty(), MediaStep.replacement(Optional.empty(), "/wp-content/uploads/2025/01/handy.heic"));
        assertEquals("handy.jpg", MediaStep.displayName(jpeg, true));
        assertEquals("riesig.jpg", MediaStep.displayName(scaled, true));
    }

    @Test
    void ignoresReplacementsOutsideTheDirectory() throws IOException {
        Path dir = Files.createDirectory(temp.toRealPath().resolve("replacements"));
        write(temp.toRealPath().resolve("draussen.heic.jpg"));

        assertEquals(Optional.empty(), MediaStep.replacement(Optional.of(dir), "/../draussen.heic"));
    }

    @Test
    void reportNamesTheWayToAReplacement() {
        String images = " (Bilder: vorher umwandeln, siehe --wp-replacements-dir)";
        assertEquals(images, MediaStep.hint(Reason.UNSUPPORTED_TYPE, Path.of("2025/01/Handy.HEIC")));
        assertEquals(images, MediaStep.hint(Reason.UNSUPPORTED_TYPE, Path.of("2024/06/bild.avif")));
        assertEquals(images, MediaStep.hint(Reason.TOO_MANY_PIXELS, Path.of("2022/07/riesig.jpg")));
        assertEquals(" (Audio und Video: vorher umpacken, siehe --wp-replacements-dir)",
                MediaStep.hint(Reason.UNSUPPORTED_TYPE, Path.of("2024/05/roh.mov")));
        assertEquals("", MediaStep.hint(Reason.UNSUPPORTED_TYPE, Path.of("2023/02/protokoll.pages")));
    }

    private static Path write(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        return Files.write(file, new byte[] {(byte) 0xff, (byte) 0xd8, (byte) 0xff});
    }
}

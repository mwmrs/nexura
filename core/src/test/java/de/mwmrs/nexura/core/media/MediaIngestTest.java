package de.mwmrs.nexura.core.media;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.mwmrs.nexura.core.config.NexuraConfig;
import de.mwmrs.nexura.core.media.UnusableFileException.Reason;
import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfigBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Files given as a path, as the importer does; images are covered by {@code ImageProcessorTest}. */
class MediaIngestTest {

    @TempDir
    Path dir;

    private final MediaIngest ingest = new MediaIngest(null, new SmallRyeConfigBuilder()
            .withMapping(NexuraConfig.class)
            .withSources(new PropertiesConfigSource(Map.of("nexura.media.max-upload-size", "1000",
                    "nexura.media.max-av-size", "10000"), "test", 100))
            .build().getConfigMapping(NexuraConfig.class));

    @Test
    void audioAndVideoStayFilesAndHaveTheirOwnLimit() throws IOException {
        byte[] mp3 = Fixtures.uniqueMp3(5000);
        Path file = write("a.jpg", mp3);
        MediaIngest.Prepared prepared = ingest.prepare(file);
        assertEquals(MediaFormat.MP3, prepared.format());
        assertEquals(file, prepared.file());
        assertNull(prepared.data());
        assertEquals(mp3.length, prepared.size());
        assertEquals(MediaIngest.sha256(mp3), MediaIngest.sha256(file));
        assertEquals(Reason.TOO_LARGE, rejected(write("b.mp3", Fixtures.uniqueMp3(20_000))));
    }

    @Test
    void otherFilesAreReadAndKeepTheUploadLimit() throws IOException {
        byte[] pdf = Fixtures.pdf();
        MediaIngest.Prepared prepared = ingest.prepare(write("a.pdf", pdf));
        assertEquals(MediaFormat.PDF, prepared.format());
        assertArrayEquals(pdf, prepared.data());
        assertEquals(pdf.length, prepared.size());
        assertNull(prepared.file());
        assertEquals(Reason.TOO_LARGE, rejected(write("b.pdf", java.util.Arrays.copyOf(pdf, 2000))));
        assertEquals(Reason.UNSUPPORTED_TYPE, rejected(write("c.mp4", Fixtures.mp4("qt  "))));
        assertEquals(Reason.UNSUPPORTED_TYPE, rejected(write("leer.mp3", new byte[0])));
    }

    private Reason rejected(Path file) {
        return assertThrows(UnusableFileException.class, () -> ingest.prepare(file)).reason();
    }

    private Path write(String name, byte[] data) throws IOException {
        return Files.write(dir.resolve(name), data);
    }
}

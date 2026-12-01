package de.mwmrs.nexura.core.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class FileSignatureTest {

    @Test
    void recognisesTheAcceptedTypes() throws Exception {
        assertEquals(Optional.of(MediaFormat.JPEG), FileSignature.detect(Fixtures.read("rotated-p3.jpg")));
        assertEquals(Optional.of(MediaFormat.PNG), FileSignature.detect(Fixtures.read("alpha.png")));
        assertEquals(Optional.of(MediaFormat.GIF), FileSignature.detect(Fixtures.read("animated.gif")));
        assertEquals(Optional.of(MediaFormat.WEBP), FileSignature.detect(Fixtures.read("plain.webp")));
        assertEquals(Optional.of(MediaFormat.PDF), FileSignature.detect(Fixtures.pdf()));
        assertEquals(Optional.of(MediaFormat.GIF), FileSignature.detect(ascii("GIF87a....")));
    }

    @Test
    void recognisesAudioAndVideo() {
        assertEquals(Optional.of(MediaFormat.MP3), FileSignature.detect(Fixtures.uniqueMp3(2000)));
        assertEquals(Optional.of(MediaFormat.MP3), FileSignature.detect(ascii("ID3\4\0\0\0\0\17\166rest")));
        assertEquals(Optional.of(MediaFormat.MP4), FileSignature.detect(Fixtures.mp4("isom")));
        assertEquals(Optional.of(MediaFormat.MP4), FileSignature.detect(Fixtures.mp4("mp42")));
        assertEquals(Optional.of(MediaFormat.M4A), FileSignature.detect(Fixtures.mp4("M4A ")));
        assertEquals(Optional.of(MediaFormat.WEBM), FileSignature.detect(Fixtures.ebml("webm")));
    }

    /** Files written by ffmpeg, not by {@link Fixtures}. */
    @Test
    void recognisesRealFiles() throws Exception {
        assertEquals(Optional.of(MediaFormat.MP3), FileSignature.detect(Fixtures.read("tiny.mp3")));
        assertEquals(Optional.of(MediaFormat.M4A), FileSignature.detect(Fixtures.read("tiny.m4a")));
        assertEquals(Optional.of(MediaFormat.MP4), FileSignature.detect(Fixtures.read("tiny.mp4")));
        assertEquals(Optional.of(MediaFormat.WEBM), FileSignature.detect(Fixtures.read("tiny.webm")));
        assertTrue(FileSignature.detect(Fixtures.read("tiny.mov")).isEmpty());
        assertTrue(FileSignature.detect(Fixtures.read("tiny.mkv")).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"qt  ", "heic", "avif", "dash", "\0\0\0\0"})
    void rejectsOtherBrands(String brand) {
        assertTrue(FileSignature.detect(Fixtures.mp4(brand)).isEmpty());
    }

    @Test
    void rejectsLookalikesOfAudioAndVideo() {
        assertTrue(FileSignature.detect(Fixtures.ebml("matroska")).isEmpty());
        assertTrue(FileSignature.detect(Fixtures.ebml("webmx")).isEmpty());
        for (int length = 0; length < 15; length++) {
            assertTrue(FileSignature.detect(Fixtures.truncated(Fixtures.ebml("webm"), length)).isEmpty());
            assertTrue(FileSignature.detect(Fixtures.truncated(Fixtures.mp4("isom"), length)).isEmpty());
        }
        // A single frame header followed by anything else.
        byte[] mp3 = Fixtures.uniqueMp3(2000);
        mp3[417] = 0;
        assertTrue(FileSignature.detect(mp3).isEmpty());
        // UTF-16 byte order mark, AAC (ADTS), Layer II, ID3 with a size that is not syncsafe.
        for (String other : new String[] {"\u00ff\u00feh\0t\0m\0l\0", "\u00ff\u00f1\u0050\u0080",
                "\u00ff\u00fd\u0090\0", "ID3\4\0\0\u0080\0\0\0", "ID3\11\0\0\0\0\0\0", "ID3",
                "RIFF\0\0\0\0AVI LIST", "OggS\0\2"}) {
            assertTrue(FileSignature.detect(ascii(other)).isEmpty(), other);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "<svg xmlns=\"http://www.w3.org/2000/svg\"/>",
        "<?xml version=\"1.0\"?><svg/>",
        "<html><script>alert(1)</script></html>",
        "RIFF\0\0\0\0WAVEfmt ",
        "II*\0", // TIFF
        "  %PDF-1.7", // PDF header not at the start
        "GIF8",
        ""})
    void rejectsEverythingElse(String content) {
        assertTrue(FileSignature.detect(ascii(content)).isEmpty());
    }

    private static byte[] ascii(String text) {
        return text.getBytes(StandardCharsets.ISO_8859_1);
    }
}

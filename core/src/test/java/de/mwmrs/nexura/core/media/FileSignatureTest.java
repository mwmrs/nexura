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

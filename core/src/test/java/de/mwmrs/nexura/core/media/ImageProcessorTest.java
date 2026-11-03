package de.mwmrs.nexura.core.media;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.core.config.NexuraConfig;
import de.mwmrs.nexura.core.media.UnusableFileException.Reason;
import de.mwmrs.nexura.core.testing.VipsTestResource;
import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfigBuilder;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Re-encoding with the libvips CLI of the production image (SPEC §11): metadata and appended
 * payloads are gone, orientation and colour profile are applied, and manipulated files, bombs,
 * slow and memory-hungry images are rejected without harming the caller.
 */
class ImageProcessorTest {

    private static final VipsTestResource VIPS = new VipsTestResource();
    private static String launcher;

    @BeforeAll
    static void startVips() {
        launcher = VIPS.start().get("nexura.media.vips-launcher");
    }

    @AfterAll
    static void stopVips() {
        VIPS.stop();
    }

    @Test
    void appliesOrientationAndRemovesMetadata() throws IOException {
        byte[] original = Fixtures.read("rotated-p3.jpg");
        assertTrue(header(original).contains("secret-artist"));

        ImageProcessor.Result result = processor(Map.of()).process(MediaFormat.JPEG, original);

        // 60×40 with EXIF orientation 6 is stored upright as 40×60.
        assertEquals(40, result.width());
        assertEquals(60, result.height());
        String header = header(result.data());
        assertTrue(header.contains("jpegload_source"), header);
        assertFalse(header.contains("secret-artist"), header);
        assertFalse(header.contains("exif"), header);
        assertFalse(header.contains("gps"), header);
        assertFalse(header.contains("icc-profile-data"), header);
        assertFalse(header.contains("orientation: 6"), header);
        // The P3 profile was applied: the colour is the sRGB red the fixture was made from.
        assertTrue(isClose(pixel(result.data()), new int[] {200, 30, 30}), header);
    }

    @Test
    void convertsCmykToSrgb() throws IOException {
        ImageProcessor.Result result = processor(Map.of()).process(MediaFormat.JPEG, Fixtures.read("cmyk.jpg"));
        String header = header(result.data());
        assertTrue(header.contains("bands: 3"), header);
        assertTrue(header.contains("interpretation: srgb"), header);
    }

    @Test
    void keepsAlphaAndOnlyTheFirstFrame() throws IOException {
        ImageProcessor processor = processor(Map.of());
        String png = header(processor.process(MediaFormat.PNG, Fixtures.read("alpha.png")).data());
        assertTrue(png.contains("bands: 4"), png);
        assertFalse(png.contains("secret-comment"), png);

        ImageProcessor.Result gif = processor.process(MediaFormat.GIF, Fixtures.read("animated.gif"));
        assertEquals(30, gif.width());
        assertEquals(20, gif.height());
        String header = header(gif.data());
        assertTrue(header.contains("gifload_source"), header);
        assertFalse(header.contains("n-pages: 3"), header);

        ImageProcessor.Result webp = processor.process(MediaFormat.WEBP, Fixtures.read("plain.webp"));
        assertEquals(60, webp.width());
    }

    @Test
    void dropsAppendedPayloads() throws IOException {
        byte[] polyglot = Fixtures.polyglot(Fixtures.read("rotated-p3.jpg"));
        byte[] result = processor(Map.of()).process(MediaFormat.JPEG, polyglot).data();
        String text = new String(result, StandardCharsets.ISO_8859_1);
        assertFalse(text.contains("<script>"));
        assertFalse(text.contains("PK\u0003\u0004"));
        assertEquals((byte) 0xD9, result[result.length - 1]);
    }

    @Test
    void rejectsDamagedFiles() throws IOException {
        ImageProcessor processor = processor(Map.of());
        byte[] jpeg = Fixtures.read("rotated-p3.jpg");
        assertReason(Reason.DAMAGED, () -> processor.process(MediaFormat.JPEG, Fixtures.truncated(jpeg, jpeg.length / 2)));
        assertReason(Reason.DAMAGED, () -> processor.process(MediaFormat.GIF,
                "GIF89a not really a gif".getBytes(StandardCharsets.US_ASCII)));
        // The signature says PNG, the content is a JPEG: the loader does not match.
        assertReason(Reason.DAMAGED, () -> processor.process(MediaFormat.PNG, jpeg));
        // A PNG bomb whose data stops after the first bytes is only caught by the decoder.
        assertReason(Reason.DAMAGED, () -> processor.process(MediaFormat.PNG, Fixtures.pngBomb(400, 300)));
    }

    @Test
    void rejectsDecompressionBombsBeforeDecoding() {
        assertReason(Reason.TOO_MANY_PIXELS,
                () -> processor(Map.of()).process(MediaFormat.PNG, Fixtures.pngBomb(100_000, 100_000)));
        assertReason(Reason.TOO_MANY_PIXELS, () -> processor(Map.of("nexura.media.max-pixels", "2399"))
                .process(MediaFormat.PNG, Fixtures.pngBomb(60, 40)));
    }

    @Test
    void limitsWebpSeparately() throws IOException {
        byte[] webp = Fixtures.read("plain.webp");
        assertReason(Reason.TOO_MANY_PIXELS, () -> processor(Map.of("nexura.media.max-webp-pixels", "2399"))
                .process(MediaFormat.WEBP, webp));
        assertEquals(60, processor(Map.of("nexura.media.max-pixels", "2399", "nexura.media.max-webp-pixels", "2400"))
                .process(MediaFormat.WEBP, webp).width());
    }

    @Test
    void killsSlowAndMemoryHungryWork() throws IOException {
        byte[] large = generate("vips gaussnoise .png 3000 2000");
        ImageProcessor processor = processor(Map.of());
        assertEquals(3000, processor.process(MediaFormat.PNG, large).width());
        assertReason(Reason.DAMAGED, () -> processor(Map.of("nexura.media.memory-limit-mib", "48"))
                .process(MediaFormat.PNG, large));
        assertReason(Reason.DAMAGED, () -> processor(Map.of("nexura.media.timeout", "PT0.05S"))
                .process(MediaFormat.PNG, large));
    }

    /** The largest images the default limits accept, under the memory limit of production. */
    @Test
    void processesImagesAtTheDefaultLimits() throws IOException {
        ImageProcessor processor = processor(Map.of());
        byte[] png = generate("vips gaussnoise .png 5000 5000 | vips bandjoin_const stdin .png \"128 64 255\"");
        assertTrue(header(png).contains("bands: 4"));
        assertEquals(5000, processor.process(MediaFormat.PNG, png).width());
        byte[] webp = generate("vips gaussnoise .png 4000 3000 | vips bandjoin_const stdin .webp \"128 64\"");
        assertEquals(4000, processor.process(MediaFormat.WEBP, webp).width());
        // One pixel more is refused before decoding.
        assertReason(Reason.TOO_MANY_PIXELS, () -> processor.process(MediaFormat.PNG, Fixtures.pngBomb(5000, 5001)));
    }

    @Test
    void neverReturnsMoreThanTheOutputLimit() throws IOException {
        byte[] large = generate("vips gaussnoise .png 3000 2000");
        assertReason(Reason.TOO_LARGE, () -> processor(Map.of("nexura.media.max-upload-size", "10000"))
                .process(MediaFormat.PNG, large));
    }

    @Test
    void sameInputGivesTheSameOutput() throws IOException {
        ImageProcessor processor = processor(Map.of());
        byte[] png = Fixtures.read("alpha.png");
        assertArrayEquals(processor.process(MediaFormat.PNG, png).data(), processor.process(MediaFormat.PNG, png).data());
    }

    // Helpers

    private static ImageProcessor processor(Map<String, String> overrides) {
        Map<String, String> properties = new HashMap<>(Map.of("nexura.media.vips-launcher", launcher));
        properties.putAll(overrides);
        NexuraConfig config = new SmallRyeConfigBuilder()
                .withMapping(NexuraConfig.class)
                .withSources(new PropertiesConfigSource(properties, "test", 100))
                .build()
                .getConfigMapping(NexuraConfig.class);
        return new ImageProcessor(config);
    }

    private static void assertReason(Reason reason, org.junit.jupiter.api.function.Executable call) {
        assertEquals(reason, assertThrows(UnusableFileException.class, call).reason());
    }

    private static String header(byte[] image) throws IOException {
        return new String(exec("vipsheader -a stdin", image), StandardCharsets.UTF_8);
    }

    private static int[] pixel(byte[] image) throws IOException {
        String[] values = new String(exec("vips getpoint stdin 1 1", image), StandardCharsets.UTF_8).strip()
                .split("\\s+");
        int[] pixel = new int[values.length];
        for (int i = 0; i < values.length; i++) {
            pixel[i] = (int) Math.round(Double.parseDouble(values[i]));
        }
        return pixel;
    }

    private static boolean isClose(int[] actual, int[] expected) {
        for (int i = 0; i < expected.length; i++) {
            if (Math.abs(actual[i] - expected[i]) > 12) {
                return false;
            }
        }
        return true;
    }

    private static byte[] generate(String script) throws IOException {
        return exec(script, new byte[0]);
    }

    private static byte[] exec(String script, byte[] input) throws IOException {
        List<String> command = new ArrayList<>(List.of(launcher.split(",")));
        command.addAll(List.of("sh", "-c", script));
        Process process = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try (var stdin = process.getOutputStream()) {
            stdin.write(input);
        } catch (IOException e) {
            // vipsheader stops reading after the header.
        }
        byte[] output = process.getInputStream().readAllBytes();
        try {
            process.waitFor();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return output;
    }
}

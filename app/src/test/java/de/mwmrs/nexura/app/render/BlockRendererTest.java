package de.mwmrs.nexura.app.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.mwmrs.nexura.core.render.BlockRenderer;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/** Renders every v1 block through the real Qute engine and the default partials (SPEC §7.2). */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class BlockRendererTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Path GOLDEN = Path.of("src/test/resources/render/all-blocks.html");

    @Inject
    BlockRenderer renderer;

    /** Golden file; set -Dgolden.update=true to rewrite it after an intended change. */
    @Test
    void rendersAllBlocksAsDocumented() throws IOException {
        String html = renderer.render(read("/render/all-blocks.json")).getValue();
        if (Boolean.getBoolean("golden.update")) {
            Files.writeString(GOLDEN, html, StandardCharsets.UTF_8);
        }
        assertEquals(Files.readString(GOLDEN, StandardCharsets.UTF_8), html);
    }

    @Test
    void outputHasNoInlineScriptsOrStyles() throws IOException {
        String html = renderer.render(read("/render/all-blocks.json")).getValue().toLowerCase(Locale.ROOT);
        assertFalse(html.contains("<script"), html);
        assertFalse(html.contains("style="), html);
        assertFalse(html.contains("<style"), html);
        assertFalse(html.contains(" on"), "no event handler attributes");
    }

    @Test
    void invalidStoredAttributesAreNeutralizedWhenRendering() throws IOException {
        JsonNode doc = JSON.readTree("""
                {"type":"doc","content":[
                  {"type":"heading","attrs":{"level":"1><script>"},"content":[{"type":"text","text":"T"}]},
                  {"type":"button","attrs":{"text":"x","url":"javascript:alert(1)"}},
                  {"type":"embed","attrs":{"url":"https://evil.example/x"}},
                  {"type":"callout","attrs":{"variant":"\\"><script>"},"content":[]},
                  {"type":"image","attrs":{"alt":"\\" onerror=\\"alert(1)","caption":"<b>c</b>"}},
                  {"type":"unknown","content":[{"type":"text","text":"gone"}]}
                ]}""");
        String html = renderer.render(doc).getValue();
        assertTrue(html.startsWith("<h2 class=\"nx-block nx-block-heading\">T</h2>"), html);
        assertFalse(html.contains("javascript:"), html);
        assertFalse(html.contains("evil.example"), html);
        assertFalse(html.contains("<script"), html);
        assertTrue(html.contains("aria-label=\"&quot; onerror=&quot;alert(1)\""), html);
        assertTrue(html.contains("&lt;b&gt;c&lt;/b&gt;"), html);
        assertTrue(html.contains("nx-callout-info"), html);
        assertFalse(html.contains("gone"), html);
    }

    @Test
    void legacyHtmlIsSanitizedWhenRendered() {
        String html = renderer.renderBody(null, "<p>Alt<img src=x onerror=alert(1)><script>x</script></p>").getValue();
        assertEquals("<p>Alt<img src=\"x\" /></p>", html);
    }

    private static JsonNode read(String resource) throws IOException {
        try (InputStream in = BlockRendererTest.class.getResourceAsStream(resource)) {
            return JSON.readTree(in);
        }
    }
}

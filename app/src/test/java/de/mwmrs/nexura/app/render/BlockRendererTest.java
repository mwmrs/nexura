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
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.UUID;
import org.hibernate.query.TypedParameterValue;
import org.hibernate.type.StandardBasicTypes;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Renders every v1 block through the real Qute engine and the default partials (SPEC §7.2). */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class BlockRendererTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Path GOLDEN = Path.of("src/test/resources/render/all-blocks.html");

    /** The media of all-blocks.json: a wide JPEG with an AI-written alt text and a small PNG without. */
    static final String PHOTO = "0f8fad5b-d9cb-469f-a165-70867728950e";
    static final String SMALL = "7c9e6679-7425-40de-944b-e07fc1f90ae7";
    static final String DELETED = "5b1c7ad0-1f49-4c7e-9a43-2f0d6c3a1e11";

    static final String AUDIO = "3d3f4a7e-64a5-4b4c-8f0f-5a2c8a3a7b10";
    static final String VIDEO = "9a1d2c3b-7e6f-4d5c-a1b2-c3d4e5f60718";

    @Inject
    BlockRenderer renderer;

    @Inject
    EntityManager entityManager;

    @BeforeEach
    void media() {
        QuarkusTransaction.requiringNew().run(() -> {
            insert(PHOTO, "image/jpeg", 2400, 1600, "Alt aus der Mediathek", false);
            entityManager.createNativeQuery("UPDATE media SET alt_ai = true WHERE public_id = CAST(?1 AS uuid)")
                    .setParameter(1, PHOTO)
                    .executeUpdate();
            insert(SMALL, "image/png", 500, 400, null, false);
            insert(DELETED, "image/png", 500, 400, null, true);
            insert(AUDIO, "audio/mpeg", null, null, null, false);
            insert(VIDEO, "video/mp4", null, null, null, false);
        });
    }

    private void insert(String id, String mimeType, Integer width, Integer height, String alt, boolean deleted) {
        entityManager.createNativeQuery("INSERT INTO media (public_id, storage_key, original_filename, mime_type,"
                        + " size_bytes, sha256, width, height, alt_text, deleted_at)"
                        + " VALUES (CAST(?1 AS uuid), ?2, 'x', ?3, 1, repeat('0', 64), ?4, ?5, ?6,"
                        + " CASE WHEN ?7 THEN now() END) ON CONFLICT (public_id) DO NOTHING")
                .setParameter(1, id)
                .setParameter(2, "media/" + id + "/original")
                .setParameter(3, mimeType)
                .setParameter(4, new TypedParameterValue<>(StandardBasicTypes.INTEGER, width))
                .setParameter(5, new TypedParameterValue<>(StandardBasicTypes.INTEGER, height))
                .setParameter(6, alt)
                .setParameter(7, deleted)
                .executeUpdate();
    }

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
                  {"type":"image","attrs":{"mediaId":"%s","alt":"\\" onerror=\\"alert(1)","caption":"<b>c</b>"}},
                  {"type":"unknown","content":[{"type":"text","text":"gone"}]}
                ]}""".formatted(PHOTO));
        String html = renderer.render(doc).getValue();
        assertTrue(html.startsWith("<h2 class=\"nx-block nx-block-heading\">T</h2>"), html);
        assertFalse(html.contains("javascript:"), html);
        assertFalse(html.contains("evil.example"), html);
        assertFalse(html.contains("<script"), html);
        assertTrue(html.contains("alt=\"&quot; onerror=&quot;alert(1)\""), html);
        assertTrue(html.contains("&lt;b&gt;c&lt;/b&gt;"), html);
        assertTrue(html.contains("nx-callout-info"), html);
        assertFalse(html.contains("gone"), html);
    }

    @Test
    void imagesComeWithSrcsetAndTheirSize() throws IOException {
        JsonNode doc = JSON.readTree("""
                {"type":"doc","content":[
                  {"type":"image","attrs":{"mediaId":"%s"}},
                  {"type":"image","attrs":{"mediaId":"%s","alt":"Eigener Text"}}
                ]}""".formatted(PHOTO, SMALL));
        String html = renderer.render(doc).getValue();
        String base = "/media/" + PHOTO + "/";
        assertTrue(html.contains("src=\"" + base + "w1280.webp\" srcset=\"" + base + "w320.webp 320w, " + base
                + "w640.webp 640w, " + base + "w960.webp 960w, " + base + "w1280.webp 1280w, " + base
                + "w1920.webp 1920w, " + base + "original.jpg 2400w\""), html);
        assertTrue(html.contains("width=\"2400\" height=\"1600\" alt=\"Alt aus der Mediathek\""), html);
        // Only variants narrower than the original; the block's text wins over the library's.
        assertTrue(html.contains("srcset=\"/media/" + SMALL + "/w320.webp 320w, /media/" + SMALL
                + "/original.png 500w\""), html);
        assertTrue(html.contains("alt=\"Eigener Text\""), html);
        assertTrue(html.contains("loading=\"lazy\""), html);
    }

    /** #101: the library's AI text is marked; a text given in the block is a person's and is not. */
    @Test
    void aiWrittenAltTextIsMarkedUnlessTheBlockHasItsOwn() throws IOException {
        JsonNode doc = JSON.readTree("""
                {"type":"doc","content":[
                  {"type":"image","attrs":{"mediaId":"%1$s"}},
                  {"type":"image","attrs":{"mediaId":"%1$s","alt":"Eigener Text"}},
                  {"type":"gallery","attrs":{"mediaIds":["%1$s","%2$s"]}}
                ]}""".formatted(PHOTO, SMALL));
        String html = renderer.render(doc).getValue();
        String[] figures = html.split("</figure>");
        assertTrue(figures[0].contains("class=\"nx-alt-ai\""), figures[0]);
        assertTrue(figures[0].contains("Bildbeschreibung von KI erstellt"), figures[0]);
        assertFalse(figures[1].contains("nx-alt-ai"), figures[1]);
        assertTrue(figures[2].contains("nx-alt-ai"), figures[2]);
        assertFalse(figures[3].contains("nx-alt-ai"), figures[3]);
    }

    @Test
    void missingAndDeletedMediaAreLeftOut() throws IOException {
        JsonNode doc = JSON.readTree("""
                {"type":"doc","content":[
                  {"type":"image","attrs":{"mediaId":"%s","caption":"weg"}},
                  {"type":"image","attrs":{"mediaId":"%s"}},
                  {"type":"gallery","attrs":{"mediaIds":["%s","%s"]}},
                  {"type":"gallery","attrs":{"mediaIds":["%s"]}}
                ]}""".formatted(DELETED, UUID.randomUUID(), DELETED, SMALL, DELETED));
        String html = renderer.render(doc).getValue();
        assertFalse(html.contains("weg"), html);
        assertFalse(html.contains(DELETED), html);
        assertEquals(1, html.split("nx-block-gallery", -1).length - 1, html);
        assertTrue(html.contains("aria-label=\"Galerie mit einem Bild\""), html);
    }

    @Test
    void audioAndVideoShowOnlyMediaOfTheirKind() throws IOException {
        JsonNode doc = JSON.readTree("""
                {"type":"doc","content":[
                  {"type":"audio","attrs":{"mediaId":"%s","caption":"\\"><script>x"}},
                  {"type":"video","attrs":{"mediaId":"%s","align":"full"}},
                  {"type":"audio","attrs":{"mediaId":"%s"}},
                  {"type":"video","attrs":{"mediaId":"%s"}},
                  {"type":"video","attrs":{"mediaId":"%s"}},
                  {"type":"image","attrs":{"mediaId":"%s"}}
                ]}""".formatted(AUDIO, VIDEO, VIDEO, PHOTO, UUID.randomUUID(), AUDIO));
        String html = renderer.render(doc).getValue();
        assertEquals(1, html.split("<audio", -1).length - 1, html);
        assertEquals(1, html.split("<video", -1).length - 1, html);
        assertFalse(html.contains("<img"), html);
        assertFalse(html.contains("<script"), html);
        assertTrue(html.contains("preload=\"none\" src=\"/media/" + AUDIO + "/original.mp3\""), html);
        assertTrue(html.contains("src=\"/media/" + VIDEO + "/original.mp4\""), html);
        assertTrue(html.contains("nx-block-video nx-align-full"), html);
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

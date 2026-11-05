package de.mwmrs.nexura.core.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class DocumentTextTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void joinsBlockTextWithLineBreaks() throws Exception {
        String doc = """
                {"type": "doc", "content": [
                  {"type": "heading", "attrs": {"level": 2}, "content": [{"type": "text", "text": "Titel"}]},
                  {"type": "paragraph", "content": [
                    {"type": "text", "text": "Fett", "marks": [{"type": "bold"}]},
                    {"type": "text", "text": " und normal"},
                    {"type": "hardBreak"},
                    {"type": "text", "text": "zweite Zeile"}]},
                  {"type": "image", "attrs": {"caption": "Bildunterschrift"}},
                  {"type": "html", "attrs": {"html": "<p>Roh <script>alert(1)</script>&amp; frei</p>"}}
                ]}
                """;
        assertEquals("Titel\nFett und normal\nzweite Zeile\nBildunterschrift\n Roh  & frei",
                DocumentText.of(JSON.readTree(doc), null));
    }

    @Test
    void fallsBackToLegacyHtml() {
        assertEquals("Alt <b> & neu", DocumentText.of(null, "<p>Alt &lt;b&gt; <!-- x --> &amp; neu</p>").strip()
                .replaceAll("\\s+", " "));
        assertEquals("", DocumentText.of(null, null));
    }
}

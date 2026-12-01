package de.mwmrs.nexura.core.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DocumentLinksTest {

    private static final UUID A = UUID.fromString("00000000-0000-4000-8000-00000000000a");
    private static final UUID B = UUID.fromString("00000000-0000-4000-8000-00000000000b");
    private static final UUID C = UUID.fromString("00000000-0000-4000-8000-00000000000c");

    @Test
    void findsMediaInLinksButtonsAndHtmlBlocks() throws Exception {
        String doc = """
                {"type": "doc", "content": [
                  {"type": "columns", "content": [{"type": "column", "content": [{"type": "paragraph", "content": [
                    {"type": "text", "text": "PDF", "marks": [{"type": "bold"},
                      {"type": "link", "attrs": {"href": "/media/%s/original.pdf"}}]},
                    {"type": "text", "text": "x", "marks": [
                      {"type": "link", "attrs": {"href": "https://other.example/media/%s/original.pdf"}}]}]}]}]},
                  {"type": "button", "attrs": {"text": "b", "url": "/media/%s/original.pdf"}},
                  {"type": "html", "attrs": {"html": "<a href='/media/%s/original.pdf'>c</a>"}},
                  {"type": "image", "attrs": {"mediaId": "00000000-0000-4000-8000-00000000000d"}}
                ]}
                """.formatted(A, "00000000-0000-4000-8000-00000000000e", B, C);
        assertEquals(Set.of(A, B, C), DocumentLinks.mediaIds(new ObjectMapper().readTree(doc)));
    }

    @Test
    void findsMediaInLegacyHtml() {
        assertEquals(Set.of(A, B), DocumentLinks.mediaIds("<p><img src=\"/media/" + A + "/w640.webp\">"
                + "<a href='/media/" + B + "/original.pdf'>x</a> /media/kein-uuid/</p>"));
        assertEquals(Set.of(), DocumentLinks.mediaIds((String) null));
    }
}

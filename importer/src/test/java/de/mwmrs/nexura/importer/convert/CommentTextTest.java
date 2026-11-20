package de.mwmrs.nexura.importer.convert;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CommentTextTest {

    private final FakeLinks links = new FakeLinks();

    @Test
    void keepsLineBreaksAndTurnsBlocksIntoParagraphs() {
        assertEquals("Eins\nzwei\n\nDrei", CommentText.of("Eins\r\nzwei\n\n\n\nDrei", links));
        assertEquals("Eins\nzwei\n\nDrei", CommentText.of("<p>Eins<br />zwei</p>\n<p>Drei</p>", links));
        assertEquals("a < b & c", CommentText.of("a &lt; b &amp; c", links));
        assertEquals("", CommentText.of(" <p> </p> ", links));
        assertEquals("", CommentText.of(null, links));
    }

    @Test
    void writesLinksAsTextWithAddress() {
        assertEquals("Siehe Verein (/verein/)", CommentText.of("Siehe <a href=\"https://famz.test/verein/\">Verein</a>", links));
        assertEquals("https://example.org/x", CommentText.of("<a href=\"https://example.org/x\">https://example.org/x</a>",
                links));
        assertEquals("Flyer (/media/" + FakeLinks.PDF_12 + "/original.pdf)", CommentText.of(
                "<a href=\"https://famz.test/wp-content/uploads/2024/05/flyer.pdf\">Flyer</a>", links));
        assertEquals("fett und Bild", CommentText.of("<strong>fett</strong> und <img src=\"x.png\" alt=\"Bild\">"
                + "<script>alert(1)</script>", links));
    }
}

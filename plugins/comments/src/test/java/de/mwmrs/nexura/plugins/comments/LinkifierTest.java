package de.mwmrs.nexura.plugins.comments;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class LinkifierTest {

    @Test
    void splitsTextAndLinks() {
        assertEquals(List.of(new SegmentView("Siehe ", null),
                        new SegmentView("https://example.org/a?b=1", "https://example.org/a?b=1"),
                        new SegmentView(" und ", null),
                        new SegmentView("http://x.example", "http://x.example")),
                Linkifier.segments("Siehe https://example.org/a?b=1 und http://x.example"));
        assertEquals(List.of(new SegmentView("nur Text", null)), Linkifier.segments("nur Text"));
        assertEquals(List.of(), Linkifier.segments(""));
    }

    @Test
    void leavesSentencePunctuationAndBracketsOutside() {
        assertEquals("https://example.org/a", Linkifier.trim("https://example.org/a."));
        assertEquals("https://example.org/a", Linkifier.trim("https://example.org/a)!?"));
        assertEquals("https://de.wikipedia.org/wiki/A_(B)", Linkifier.trim("https://de.wikipedia.org/wiki/A_(B)"));
        assertEquals(List.of(new SegmentView("(", null), new SegmentView("https://x.example", "https://x.example"),
                new SegmentView(").", null)), Linkifier.segments("(https://x.example)."));
    }

    @Test
    void linksOnlyHttpAddressesWithAHost() {
        assertEquals(List.of(new SegmentView("javascript:alert(1) data:text/html,x ftp://x.example", null)),
                Linkifier.segments("javascript:alert(1) data:text/html,x ftp://x.example"));
        assertEquals(List.of(new SegmentView("http://", null)), Linkifier.segments("http://"));
        assertEquals(List.of(new SegmentView("<", null), new SegmentView("https://x.example", "https://x.example"),
                new SegmentView(">\"", null)), Linkifier.segments("<https://x.example>\""));
    }

    @Test
    void countsLinks() {
        assertEquals(0, Linkifier.count("keine"));
        assertEquals(3, Linkifier.count("a http://a.example b HTTPS://B.example\nc https://c.example/x."));
        assertEquals(0, Linkifier.count("http:// https://"));
    }
}

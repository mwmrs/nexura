package de.mwmrs.nexura.plugin.text;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class LinkifierTest {

    @Test
    void splitsTextAndLinks() {
        assertEquals(List.of(new Segment("Siehe ", null),
                        new Segment("https://example.org/a?b=1", "https://example.org/a?b=1"),
                        new Segment(" und ", null),
                        new Segment("http://x.example", "http://x.example")),
                Linkifier.segments("Siehe https://example.org/a?b=1 und http://x.example"));
        assertEquals(List.of(new Segment("nur Text", null)), Linkifier.segments("nur Text"));
        assertEquals(List.of(), Linkifier.segments(""));
    }

    @Test
    void leavesSentencePunctuationAndBracketsOutside() {
        assertEquals("https://example.org/a", Linkifier.trim("https://example.org/a."));
        assertEquals("https://example.org/a", Linkifier.trim("https://example.org/a)!?"));
        assertEquals("https://de.wikipedia.org/wiki/A_(B)", Linkifier.trim("https://de.wikipedia.org/wiki/A_(B)"));
        assertEquals(List.of(new Segment("(", null), new Segment("https://x.example", "https://x.example"),
                new Segment(").", null)), Linkifier.segments("(https://x.example)."));
    }

    @Test
    void linksOnlyHttpAddressesWithAHost() {
        assertEquals(List.of(new Segment("javascript:alert(1) data:text/html,x ftp://x.example", null)),
                Linkifier.segments("javascript:alert(1) data:text/html,x ftp://x.example"));
        assertEquals(List.of(new Segment("http://", null)), Linkifier.segments("http://"));
        assertEquals(List.of(new Segment("<", null), new Segment("https://x.example", "https://x.example"),
                new Segment(">\"", null)), Linkifier.segments("<https://x.example>\""));
    }

    @Test
    void countsLinks() {
        assertEquals(0, Linkifier.count("keine"));
        assertEquals(3, Linkifier.count("a http://a.example b HTTPS://B.example\nc https://c.example/x."));
        assertEquals(0, Linkifier.count("http:// https://"));
    }
}

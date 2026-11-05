package de.mwmrs.nexura.core.site;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class XmlWriterTest {

    @Test
    void escapesTextAndAttributes() {
        String xml = new XmlWriter().start("a").attribute("href", "x\"<&>").element("b", "<script>&amp;").end()
                .finish();
        assertEquals("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<a href=\"x&quot;&lt;&amp;&gt;\"><b>&lt;script&gt;&amp;amp;</b></a>\n", xml);
    }

    @Test
    void dropsCharactersXmlDoesNotAllow() {
        assertEquals("Titel mit Steuerzeichen", XmlWriter.clean("Titel\u0000 mit\u0008 Steuer\u001Fzeichen"));
        assertEquals("ok", XmlWriter.clean("o\uD800k￾"));
        assertEquals("Emoji 😀 und\ttab", XmlWriter.clean("Emoji 😀 und\ttab"));
    }

    @Test
    void omitsNullElements() {
        assertEquals("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<a></a>\n",
                new XmlWriter().start("a").element("b", null).end().finish());
    }
}

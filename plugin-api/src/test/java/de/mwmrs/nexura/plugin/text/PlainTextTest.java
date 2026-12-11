package de.mwmrs.nexura.plugin.text;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class PlainTextTest {

    @Test
    void normalizesLineBreaksControlCharactersAndBlankLines() {
        assertEquals("a\nb\n\nc", PlainText.normalize("  a\r\nb\r\r\n\n\n\nc  \n"));
        assertEquals("ab\tc", PlainText.normalize("a\u0000b\u0007\tc\u009b"));
        assertEquals("abc", PlainText.normalize("a‮b⁦c⁩"));
        assertEquals("zeile", PlainText.normalize("zeile   \n   "));
        assertEquals("", PlainText.normalize(null));
        assertEquals("é", PlainText.normalize("é"), "NFC");
    }

    @Test
    void countsCodePoints() {
        assertEquals(2, PlainText.length("😀😀"));
    }

    @Test
    void splitsParagraphsAndLines() {
        List<Paragraph> paragraphs = PlainText.paragraphs("eins\nzwei\n\ndrei");
        assertEquals(2, paragraphs.size());
        assertEquals(List.of(new Line(List.of(new Segment("eins", null))),
                new Line(List.of(new Segment("zwei", null)))), paragraphs.get(0).lines());
        assertEquals(List.of(new Line(List.of(new Segment("drei", null)))), paragraphs.get(1).lines());
    }
}

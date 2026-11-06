package de.mwmrs.nexura.plugins.comments;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class CommentTextTest {

    @Test
    void normalizesLineBreaksControlCharactersAndBlankLines() {
        assertEquals("a\nb\n\nc", CommentText.normalize("  a\r\nb\r\r\n\n\n\nc  \n"));
        assertEquals("ab\tc", CommentText.normalize("a\u0000b\u0007\tc\u009b"));
        assertEquals("abc", CommentText.normalize("a‮b⁦c⁩"));
        assertEquals("zeile", CommentText.normalize("zeile   \n   "));
        assertEquals("", CommentText.normalize(null));
        assertEquals("é", CommentText.normalize("é"), "NFC");
    }

    @Test
    void countsCodePoints() {
        assertEquals(2, CommentText.length("😀😀"));
    }

    @Test
    void splitsParagraphsAndLines() {
        List<ParagraphView> paragraphs = CommentText.paragraphs("eins\nzwei\n\ndrei");
        assertEquals(2, paragraphs.size());
        assertEquals(List.of(new LineView(List.of(new SegmentView("eins", null))),
                new LineView(List.of(new SegmentView("zwei", null)))), paragraphs.get(0).lines());
        assertEquals(List.of(new LineView(List.of(new SegmentView("drei", null)))), paragraphs.get(1).lines());
    }
}

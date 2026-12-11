package de.mwmrs.nexura.plugin.text;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Plain text that people type, e.g. comments (SPEC §9) and liveblog entries: normalized when saved,
 * split into paragraphs, lines and link segments for output. Nothing here produces HTML; templates
 * render the segments with escaping.
 */
public final class PlainText {

    private static final Pattern BLANK_LINES = Pattern.compile("\n{3,}");
    private static final Pattern PARAGRAPH = Pattern.compile("\n\\s*\n");

    /**
     * Line breaks become {@code \n}, the text is NFC-normalized, control characters (except line
     * break and tab) and bidi overrides are dropped, trailing spaces of lines and more than one
     * empty line in a row removed, and the whole text is stripped.
     */
    public static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        String text = Normalizer.normalize(raw.replace("\r\n", "\n").replace('\r', '\n'), Normalizer.Form.NFC);
        StringBuilder clean = new StringBuilder(text.length());
        text.codePoints().filter(PlainText::allowed).forEach(clean::appendCodePoint);
        String[] lines = clean.toString().split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            lines[i] = lines[i].stripTrailing();
        }
        return BLANK_LINES.matcher(String.join("\n", lines)).replaceAll("\n\n").strip();
    }

    /** Length in characters as people count them (code points). */
    public static int length(String text) {
        return text.codePointCount(0, text.length());
    }

    /** Paragraphs (separated by an empty line) of lines, each line as text and link segments. */
    public static List<Paragraph> paragraphs(String text) {
        List<Paragraph> paragraphs = new ArrayList<>();
        for (String paragraph : PARAGRAPH.split(text)) {
            if (paragraph.isBlank()) {
                continue;
            }
            List<Line> lines = new ArrayList<>();
            for (String line : paragraph.strip().split("\n")) {
                lines.add(new Line(Linkifier.segments(line)));
            }
            paragraphs.add(new Paragraph(List.copyOf(lines)));
        }
        return List.copyOf(paragraphs);
    }

    /** Number of {@code http(s)} links in the text, as {@link #paragraphs} would render them. */
    public static int linkCount(String text) {
        return Linkifier.count(text);
    }

    private static boolean allowed(int codePoint) {
        if (codePoint == '\n' || codePoint == '\t') {
            return true;
        }
        if (Character.getType(codePoint) == Character.CONTROL) {
            return false;
        }
        // LRE, RLE, PDF, LRO, RLO and LRI, RLI, FSI, PDI: they can reorder the text around them
        return !(codePoint >= 0x202A && codePoint <= 0x202E) && !(codePoint >= 0x2066 && codePoint <= 0x2069);
    }

    private PlainText() {
    }
}

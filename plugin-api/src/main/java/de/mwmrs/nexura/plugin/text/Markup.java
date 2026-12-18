package de.mwmrs.nexura.plugin.text;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A small markup for texts that editors write, e.g. liveblog entries (SPEC §12). It understands
 * {@code [Text](https://…)}, {@code **bold**}, {@code *italic*} and lists whose lines start with
 * {@code - }; everything else stays text, so plain text keeps its meaning. Bare addresses become
 * links that show only their host. Like {@link PlainText}, nothing here produces HTML: the result
 * is blocks of lines of segments that templates render with escaping.
 *
 * <p>Markers only count where they make sense: an opening {@code *} or {@code **} must not follow
 * a letter or digit and must be followed by text, a closing one must follow text and not be
 * followed by a letter or digit, and both must be on the same line. So gender stars such as
 * {@code Bürger*innen} and arithmetic such as {@code 2*3} stay as they are. A backslash keeps
 * {@code *}, {@code [}, {@code ]} and {@code \} literal.
 */
public final class Markup {

    /**
     * A paragraph (lines separated by single line breaks) or a list (one item per line).
     */
    public record Block(boolean list, List<Line> lines) {
    }

    private static final Pattern PARAGRAPH = Pattern.compile("\n\\s*\n");
    private static final Pattern ITEM = Pattern.compile("^\\s*[-*•]\\s+(\\S.*)$");
    private static final Pattern LINK = Pattern.compile("\\[([^\\[\\]\\n]{1,500})\\]\\(([^\\s()]{1,2000})\\)");
    private static final String ESCAPABLE = "*[]\\";

    /** The blocks of text normalized with {@link PlainText#normalize}. */
    public static List<Block> blocks(String text) {
        List<Block> blocks = new ArrayList<>();
        for (String chunk : PARAGRAPH.split(text == null ? "" : text)) {
            if (chunk.isBlank()) {
                continue;
            }
            List<Line> lines = new ArrayList<>();
            boolean list = false;
            for (String raw : chunk.strip().split("\n")) {
                Matcher item = ITEM.matcher(raw);
                boolean isItem = item.matches();
                if (isItem != list && !lines.isEmpty()) {
                    blocks.add(new Block(list, List.copyOf(lines)));
                    lines.clear();
                }
                list = isItem;
                lines.add(new Line(inline(isItem ? item.group(1) : raw.strip())));
            }
            blocks.add(new Block(list, List.copyOf(lines)));
        }
        return List.copyOf(blocks);
    }

    /**
     * The text as it reads without markup, on one line: e.g. for a teaser or a list of headlines.
     * Links count with their text.
     */
    public static String plain(String text) {
        StringBuilder plain = new StringBuilder();
        for (Block block : blocks(text)) {
            for (Line line : block.lines()) {
                if (!plain.isEmpty()) {
                    plain.append(' ');
                }
                line.segments().forEach(segment -> plain.append(segment.text()));
            }
        }
        return plain.toString();
    }

    /** The segments of one line. */
    static List<Segment> inline(String line) {
        List<Segment> segments = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        boolean strong = false;
        boolean em = false;
        int n = line.length();
        int i = 0;
        while (i < n) {
            char c = line.charAt(i);
            if (c == '\\' && i + 1 < n && ESCAPABLE.indexOf(line.charAt(i + 1)) >= 0) {
                text.append(line.charAt(i + 1));
                i += 2;
                continue;
            }
            if (c == '[') {
                Matcher link = LINK.matcher(line).region(i, n);
                if (link.lookingAt() && Linkifier.valid(link.group(2))) {
                    flush(segments, text, strong, em);
                    segments.add(new Segment(link.group(1).strip(), link.group(2), strong, em));
                    i = link.end();
                    continue;
                }
            }
            if (c == '*') {
                int width = i + 1 < n && line.charAt(i + 1) == '*' ? 2 : 1;
                boolean open = width == 2 ? strong : em;
                if (open ? closes(line, i, width) : opens(line, i, width) && closer(line, i + width, width) > 0) {
                    flush(segments, text, strong, em);
                    if (width == 2) {
                        strong = !strong;
                    } else {
                        em = !em;
                    }
                    i += width;
                    continue;
                }
            }
            if ((c == 'h' || c == 'H') && (i == 0 || !Character.isLetterOrDigit(line.charAt(i - 1)))) {
                Matcher bare = Linkifier.URL.matcher(line).region(i, n);
                if (bare.lookingAt()) {
                    String address = Linkifier.trim(bare.group());
                    if (Linkifier.valid(address)) {
                        flush(segments, text, strong, em);
                        segments.add(new Segment(host(address), address, strong, em));
                        i += address.length();
                        continue;
                    }
                }
            }
            text.append(c);
            i++;
        }
        flush(segments, text, strong, em);
        return List.copyOf(segments);
    }

    /** The host of an address without {@code www.}, as the text of a bare link. */
    static String host(String address) {
        try {
            String host = new URI(address).getHost().toLowerCase(Locale.ROOT);
            return host.startsWith("www.") ? host.substring(4) : host;
        } catch (URISyntaxException e) {
            return address;
        }
    }

    private static void flush(List<Segment> segments, StringBuilder text, boolean strong, boolean em) {
        if (!text.isEmpty()) {
            segments.add(new Segment(text.toString(), null, strong, em));
            text.setLength(0);
        }
    }

    /** An opening marker: not after a letter or digit, followed by text. */
    private static boolean opens(String line, int at, int width) {
        int next = at + width;
        return (at == 0 || !Character.isLetterOrDigit(line.charAt(at - 1)))
                && next < line.length() && !Character.isWhitespace(line.charAt(next)) && line.charAt(next) != '*';
    }

    /** A closing marker: after text, not followed by a letter or digit. */
    private static boolean closes(String line, int at, int width) {
        int next = at + width;
        return at > 0 && !Character.isWhitespace(line.charAt(at - 1)) && line.charAt(at - 1) != '*'
                && (next >= line.length() || !Character.isLetterOrDigit(line.charAt(next)) && line.charAt(next) != '*');
    }

    /** The position of a closing marker of this width after {@code from}, or -1. */
    private static int closer(String line, int from, int width) {
        for (int j = from + 1; j < line.length(); j++) {
            if (line.charAt(j) != '*') {
                continue;
            }
            int run = 1;
            while (j + run < line.length() && line.charAt(j + run) == '*') {
                run++;
            }
            if (run == width && closes(line, j, width)) {
                return j;
            }
            j += run - 1;
        }
        return -1;
    }

    private Markup() {
    }
}

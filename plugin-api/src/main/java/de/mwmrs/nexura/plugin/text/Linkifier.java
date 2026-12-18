package de.mwmrs.nexura.plugin.text;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds {@code http(s)} addresses in plain text (SPEC §9). The result is a list of segments that
 * the partial renders with escaping; nothing here produces HTML.
 */
final class Linkifier {

    static final Pattern URL = Pattern.compile("(?i)\\bhttps?://[^\\s<>\"'`]+");
    private static final String TRAILING = ".,;:!?*'\"";

    /** The line as text segments ({@code href} null) and link segments. */
    static List<Segment> segments(String line) {
        List<Segment> segments = new ArrayList<>();
        Matcher matcher = URL.matcher(line);
        int position = 0;
        while (matcher.find()) {
            String link = trim(matcher.group());
            if (!valid(link)) {
                continue;
            }
            if (matcher.start() > position) {
                segments.add(new Segment(line.substring(position, matcher.start()), null));
            }
            segments.add(new Segment(link, link));
            position = matcher.start() + link.length();
        }
        if (position < line.length()) {
            segments.add(new Segment(line.substring(position), null));
        }
        return List.copyOf(segments);
    }

    /** Number of links in the text, as {@link #segments} would render them. */
    static int count(String text) {
        int count = 0;
        Matcher matcher = URL.matcher(text);
        while (matcher.find()) {
            if (valid(trim(matcher.group()))) {
                count++;
            }
        }
        return count;
    }

    /** Drops punctuation that ends the sentence rather than the address, and unbalanced closing brackets. */
    static String trim(String link) {
        String result = link;
        boolean changed = true;
        while (changed && !result.isEmpty()) {
            changed = false;
            char last = result.charAt(result.length() - 1);
            if (TRAILING.indexOf(last) >= 0
                    || last == ')' && unbalanced(result, '(', ')')
                    || last == ']' && unbalanced(result, '[', ']')) {
                result = result.substring(0, result.length() - 1);
                changed = true;
            }
        }
        return result;
    }

    private static boolean unbalanced(String text, char open, char close) {
        return text.chars().filter(c -> c == close).count() > text.chars().filter(c -> c == open).count();
    }

    /** Whether the address is an absolute {@code http(s)} address with a host. */
    static boolean valid(String link) {
        try {
            URI uri = new URI(link);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            return (scheme.equals("http") || scheme.equals("https")) && uri.getHost() != null;
        } catch (URISyntaxException e) {
            return false;
        }
    }

    private Linkifier() {
    }
}

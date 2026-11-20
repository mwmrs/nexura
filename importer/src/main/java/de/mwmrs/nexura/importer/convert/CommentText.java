package de.mwmrs.nexura.importer.convert;

import java.util.Set;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;

/**
 * WordPress comment HTML to the plain text of the comments plugin (SPEC §9, §16.2 step 5).
 * WordPress keeps the line breaks of a comment in the text and adds paragraphs only on output, so
 * line breaks in text stay; {@code <br>} becomes a line break, block elements become paragraphs.
 * A link keeps its text, followed by its address in parentheses unless the text is the address;
 * own addresses and uploads become paths, as in content.
 */
public final class CommentText {

    /** Longest comment the plugin accepts ({@code plg_comments_comment.body}). */
    public static final int MAX_LENGTH = 20_000;

    private static final Set<String> BLOCKS = Set.of("p", "div", "blockquote", "ul", "ol", "li", "pre",
            "h1", "h2", "h3", "h4", "h5", "h6", "table", "tr", "figure");
    private static final Pattern BLANK_LINES = Pattern.compile("\n{3,}");
    private static final Pattern TRAILING_SPACE = Pattern.compile("[ \\t]+\n");

    private CommentText() {
    }

    /** The plain text; empty if nothing but markup and whitespace is left. */
    public static String of(String html, Links links) {
        if (html == null || html.isBlank()) {
            return "";
        }
        Element body = Jsoup.parseBodyFragment(html.replace("\r\n", "\n").replace('\r', '\n')).body();
        StringBuilder text = new StringBuilder();
        append(body, text, links);
        String result = TRAILING_SPACE.matcher(text.toString()).replaceAll("\n");
        return BLANK_LINES.matcher(result).replaceAll("\n\n").strip();
    }

    private static void append(Node node, StringBuilder text, Links links) {
        for (Node child : node.childNodes()) {
            switch (child) {
                case TextNode t -> text.append(t.getWholeText());
                case Element e when e.normalName().equals("br") -> text.append('\n');
                case Element e when e.normalName().equals("a") && !e.attr("href").isBlank() -> link(e, text, links);
                case Element e when e.normalName().equals("img") -> {
                    if (!e.attr("alt").isBlank()) {
                        text.append(e.attr("alt"));
                    }
                }
                case Element e when BLOCKS.contains(e.normalName()) -> {
                    text.append("\n\n");
                    append(e, text, links);
                    text.append("\n\n");
                }
                case Element e -> append(e, text, links);
                default -> {
                    // comments, data nodes (script/style)
                }
            }
        }
    }

    private static void link(Element a, StringBuilder text, Links links) {
        String href = a.attr("href").strip();
        String target = switch (links.upload(href)) {
            case Links.Upload.Imported imported -> imported.path();
            default -> links.relativize(href);
        };
        StringBuilder label = new StringBuilder();
        append(a, label, links);
        String shown = label.toString().strip();
        if (shown.isEmpty() || shown.equals(href) || shown.equals(target)) {
            text.append(target);
        } else {
            text.append(shown).append(" (").append(target).append(')');
        }
    }
}

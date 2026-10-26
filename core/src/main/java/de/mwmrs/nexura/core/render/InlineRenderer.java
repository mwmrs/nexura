package de.mwmrs.nexura.core.render;

import com.fasterxml.jackson.databind.JsonNode;
import de.mwmrs.nexura.core.html.UrlPolicy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Renders inline content (text with marks, hard breaks) in Java (SPEC §7.2). All text is
 * escaped; link targets pass {@link UrlPolicy} or the link is dropped and only its text remains.
 */
final class InlineRenderer {

    /** Mark order from outside to inside, so nesting is stable regardless of the input order. */
    private static final List<String> ORDER = List.of("link", "bold", "italic", "underline", "strike",
            "highlight", "subscript", "superscript", "code");

    private static final Map<String, String> TAGS = Map.of(
            "bold", "strong", "italic", "em", "underline", "u", "strike", "s", "highlight", "mark",
            "subscript", "sub", "superscript", "sup", "code", "code");

    private InlineRenderer() {
    }

    static String render(JsonNode content) {
        if (content == null || !content.isArray()) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        for (JsonNode node : content) {
            switch (node.path("type").asText()) {
                case "text" -> out.append(text(node));
                case "hardBreak" -> out.append("<br>");
                default -> BlockRenderer.LOG.warnf("Skipping unknown inline node %s", node.path("type").asText());
            }
        }
        return out.toString();
    }

    /** Plain text of inline content without marks, e.g. for code blocks. */
    static String plainText(JsonNode content) {
        if (content == null || !content.isArray()) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        for (JsonNode node : content) {
            out.append(node.path("text").asText());
        }
        return out.toString();
    }

    private static String text(JsonNode node) {
        String html = Html.escape(node.path("text").asText());
        List<JsonNode> marks = new ArrayList<>();
        node.path("marks").forEach(marks::add);
        marks.removeIf(mark -> !ORDER.contains(mark.path("type").asText()));
        marks.sort((a, b) -> ORDER.indexOf(b.path("type").asText()) - ORDER.indexOf(a.path("type").asText()));
        for (JsonNode mark : marks) {
            String type = mark.path("type").asText();
            html = type.equals("link") ? link(mark.path("attrs"), html) : wrap(TAGS.get(type), html);
        }
        return html;
    }

    private static String link(JsonNode attrs, String inner) {
        Optional<String> href = UrlPolicy.check(attrs.path("href").asText(null));
        if (href.isEmpty()) {
            return inner;
        }
        StringBuilder a = new StringBuilder("<a href=\"").append(Html.escape(href.get())).append('"');
        if ("_blank".equals(attrs.path("target").asText())) {
            a.append(" target=\"_blank\"");
        }
        if (UrlPolicy.isExternal(href.get())) {
            a.append(" rel=\"noopener noreferrer\"");
        }
        return a.append('>').append(inner).append("</a>").toString();
    }

    private static String wrap(String tag, String inner) {
        return "<" + tag + ">" + inner + "</" + tag + ">";
    }
}

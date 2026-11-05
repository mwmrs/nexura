package de.mwmrs.nexura.core.render;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.regex.Pattern;

/**
 * The plain text of a post or page for analysis (e.g. word counts), never for output: block
 * text separated by line breaks, without marks; HTML blocks and imported legacy HTML with
 * their tags removed.
 */
public final class DocumentText {

    private static final Pattern IGNORED = Pattern.compile("(?is)<(script|style)\\b.*?</\\1\\s*>|<!--.*?-->");
    private static final Pattern TAG = Pattern.compile("(?s)<[^>]*>");
    private static final Pattern BLANK_LINES = Pattern.compile("\\n\\s*\\n+");

    private DocumentText() {
    }

    /** The document's text, or that of the legacy HTML when there is no document. */
    public static String of(JsonNode document, String legacyHtml) {
        StringBuilder out = new StringBuilder();
        if (document != null && document.isObject() && "doc".equals(document.path("type").asText())) {
            collect(document, out);
        } else if (legacyHtml != null) {
            out.append(stripTags(legacyHtml));
        }
        return BLANK_LINES.matcher(out.toString().strip()).replaceAll("\n");
    }

    static String stripTags(String html) {
        String text = TAG.matcher(IGNORED.matcher(html).replaceAll(" ")).replaceAll(" ");
        return text.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&#39;", "'").replace("&amp;", "&");
    }

    private static void collect(JsonNode node, StringBuilder out) {
        switch (node.path("type").asText()) {
            case "text" -> out.append(node.path("text").asText());
            case "hardBreak" -> out.append('\n');
            case "html" -> out.append(stripTags(node.path("attrs").path("html").asText())).append('\n');
            default -> {
                for (JsonNode child : node.path("content")) {
                    collect(child, out);
                }
                JsonNode caption = node.path("attrs").path("caption");
                if (caption.isTextual()) {
                    out.append('\n').append(caption.asText());
                }
                out.append('\n');
            }
        }
    }
}

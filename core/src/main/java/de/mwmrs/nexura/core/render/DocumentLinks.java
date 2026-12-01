package de.mwmrs.nexura.core.render;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The link targets of a block document: {@code href} of link marks and {@code url} of buttons. */
public final class DocumentLinks {

    /** Deeper than {@link DocumentSchema#MAX_DEPTH}, so every document the schema accepts is fully covered. */
    private static final int MAX_DEPTH = DocumentSchema.MAX_DEPTH + 1;

    private static final Pattern MEDIA = Pattern.compile(
            "/media/([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})/");

    private DocumentLinks() {
    }

    /**
     * The media the document links to ({@code /media/{id}/…}): link marks, buttons and {@code html}
     * blocks. Blocks that show media are in {@link DocumentSchema#mediaIds}.
     */
    public static Set<UUID> mediaIds(JsonNode doc) {
        Set<UUID> ids = new LinkedHashSet<>();
        if (doc != null) {
            collect(doc, ids, 0);
        }
        return ids;
    }

    /** The media that HTML (imported legacy HTML, {@code html} blocks) links to or shows. */
    public static Set<UUID> mediaIds(String html) {
        Set<UUID> ids = new LinkedHashSet<>();
        if (html != null) {
            Matcher matcher = MEDIA.matcher(html);
            while (matcher.find()) {
                ids.add(UUID.fromString(matcher.group(1)));
            }
        }
        return ids;
    }

    private static void collect(JsonNode node, Set<UUID> ids, int depth) {
        if (depth > MAX_DEPTH || !node.isObject()) {
            return;
        }
        switch (node.path("type").asText()) {
            case "button" -> target(node.path("attrs").path("url").asText(), ids);
            case "html" -> ids.addAll(mediaIds(node.path("attrs").path("html").asText()));
            default -> { }
        }
        node.path("marks").forEach(mark -> {
            if ("link".equals(mark.path("type").asText())) {
                target(mark.path("attrs").path("href").asText(), ids);
            }
        });
        node.path("content").forEach(child -> collect(child, ids, depth + 1));
    }

    private static void target(String url, Set<UUID> ids) {
        Matcher matcher = MEDIA.matcher(url);
        if (matcher.lookingAt()) {
            ids.add(UUID.fromString(matcher.group(1)));
        }
    }

    /** A copy of {@code doc} with every link target passed through {@code rewrite}; text values only. */
    public static JsonNode rewrite(JsonNode doc, UnaryOperator<String> rewrite) {
        if (doc == null || doc.isNull()) {
            return doc;
        }
        JsonNode copy = doc.deepCopy();
        walk(copy, rewrite, 0);
        return copy;
    }

    private static void walk(JsonNode node, UnaryOperator<String> rewrite, int depth) {
        if (depth > MAX_DEPTH || !node.isObject()) {
            return; // the schema check reports documents that are too deep or malformed
        }
        if ("button".equals(node.path("type").asText())) {
            replace(node.get("attrs"), "url", rewrite);
        }
        JsonNode marks = node.get("marks");
        if (marks != null && marks.isArray()) {
            for (JsonNode mark : marks) {
                if (mark.isObject() && "link".equals(mark.path("type").asText())) {
                    replace(mark.get("attrs"), "href", rewrite);
                }
            }
        }
        JsonNode content = node.get("content");
        if (content != null && content.isArray()) {
            for (JsonNode child : content) {
                walk(child, rewrite, depth + 1);
            }
        }
    }

    private static void replace(JsonNode attrs, String field, UnaryOperator<String> rewrite) {
        if (attrs instanceof ObjectNode object && object.path(field).isTextual()) {
            object.put(field, rewrite.apply(object.get(field).asText()));
        }
    }
}

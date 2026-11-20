package de.mwmrs.nexura.core.render;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.function.UnaryOperator;

/** Rewrites the link targets of a block document: {@code href} of link marks and {@code url} of buttons. */
public final class DocumentLinks {

    /** Deeper than {@link DocumentSchema#MAX_DEPTH}, so every document the schema accepts is fully covered. */
    private static final int MAX_DEPTH = DocumentSchema.MAX_DEPTH + 1;

    private DocumentLinks() {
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

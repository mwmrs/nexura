package de.mwmrs.nexura.plugin;

import java.util.Map;

/**
 * Changes the block document of a post or page before it is rendered (SPEC §12). Filters run
 * in the order of their {@code @jakarta.annotation.Priority} (lowest first) and get the result
 * of the previous one; nothing is stored.
 *
 * <p>The document is the editor's JSON as maps and lists ({@code {"type": "doc", "content": […]}}).
 * The result passes the same checks as stored content: unknown block types and attributes are
 * dropped and HTML is sanitized. Imported legacy HTML is not filtered.
 */
public interface ContentRenderFilter {

    /** Returns the document to render; may return the given one (a copy, so changing it is fine). */
    Map<String, Object> filter(ContentRef content, Map<String, Object> document);
}

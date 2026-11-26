package de.mwmrs.nexura.core.content;

import java.util.Set;

/**
 * Restricts a post list to a term and/or an author and leaves out the given post IDs.
 * Null means no restriction.
 */
public record ContentFilter(Long termId, Long authorId, Set<Long> excluded) {

    public static final ContentFilter NONE = new ContentFilter(null, null, Set.of());

    public ContentFilter {
        excluded = excluded == null ? Set.of() : Set.copyOf(excluded);
    }

    public static ContentFilter term(long termId) {
        return new ContentFilter(termId, null, Set.of());
    }

    public static ContentFilter author(long authorId) {
        return new ContentFilter(null, authorId, Set.of());
    }

    /** The same filter that also leaves out {@code ids}, e.g. posts already shown on the page. */
    public ContentFilter excluding(Set<Long> ids) {
        return new ContentFilter(termId, authorId, ids);
    }
}

package de.mwmrs.nexura.core.content;

import java.time.OffsetDateTime;
import java.util.Set;

/**
 * Restricts a post list to a term, an author, journalistic formats and/or a publication time, and
 * leaves out the given post IDs. Null or an empty set means no restriction.
 *
 * @param formats        only posts with one of these formats
 * @param publishedAfter only posts published at or after this time
 */
public record ContentFilter(Long termId, Long authorId, Set<ContentFormat> formats, OffsetDateTime publishedAfter,
        Set<Long> excluded) {

    public static final ContentFilter NONE = new ContentFilter(null, null, Set.of(), null, Set.of());

    public ContentFilter {
        formats = formats == null ? Set.of() : Set.copyOf(formats);
        excluded = excluded == null ? Set.of() : Set.copyOf(excluded);
    }

    public static ContentFilter term(long termId) {
        return new ContentFilter(termId, null, Set.of(), null, Set.of());
    }

    public static ContentFilter author(long authorId) {
        return new ContentFilter(null, authorId, Set.of(), null, Set.of());
    }

    /** The same filter for posts with one of these formats; an empty set allows every post. */
    public ContentFilter withFormats(Set<ContentFormat> allowed) {
        return new ContentFilter(termId, authorId, allowed, publishedAfter, excluded);
    }

    /** The same filter for posts published at or after {@code time}. */
    public ContentFilter publishedSince(OffsetDateTime time) {
        return new ContentFilter(termId, authorId, formats, time, excluded);
    }

    /** The same filter that also leaves out {@code ids}, e.g. posts already shown on the page. */
    public ContentFilter excluding(Set<Long> ids) {
        return new ContentFilter(termId, authorId, formats, publishedAfter, ids);
    }
}

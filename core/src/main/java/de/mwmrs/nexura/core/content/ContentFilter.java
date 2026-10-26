package de.mwmrs.nexura.core.content;

/** Restricts a post list to a term and/or an author. Null means no restriction. */
public record ContentFilter(Long termId, Long authorId) {

    public static final ContentFilter NONE = new ContentFilter(null, null);

    public static ContentFilter term(long termId) {
        return new ContentFilter(termId, null);
    }

    public static ContentFilter author(long authorId) {
        return new ContentFilter(null, authorId);
    }
}

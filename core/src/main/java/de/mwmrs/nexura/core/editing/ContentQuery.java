package de.mwmrs.nexura.core.editing;

import de.mwmrs.nexura.core.content.ContentStatus;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.content.Visibility;

/**
 * Filters, sorting and paging of the content list (SPEC §14). All filters are optional; without
 * a status filter, trashed content is left out.
 *
 * @param search part of the title, case-insensitive
 */
public record ContentQuery(ContentType type, ContentStatus status, Visibility visibility, Long authorId,
        Long termId, String search, Sort sort, boolean descending, int page, int size) {

    public static final int MAX_SIZE = 100;

    /** Allowlist of sort fields. */
    public enum Sort {
        UPDATED_AT("c.updatedAt"),
        PUBLISHED_AT("c.publishedAt"),
        TITLE("lower(c.title)");

        final String expression;

        Sort(String expression) {
            this.expression = expression;
        }
    }
}

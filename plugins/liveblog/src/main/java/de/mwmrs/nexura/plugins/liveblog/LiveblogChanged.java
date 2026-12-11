package de.mwmrs.nexura.plugins.liveblog;

/**
 * A liveblog changed (new, changed or deleted entry, closed, reopened). Fired by
 * {@link LiveblogService} and observed after the commit by {@link LiveblogHub}, which sends the
 * changes to the open streams.
 */
public record LiveblogChanged(long contentId) {
}

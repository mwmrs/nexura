package de.mwmrs.nexura.plugin.content;

/**
 * A live post or page that the current visitor may read.
 *
 * @param type            {@code post} or {@code page}
 * @param url             the site-relative permalink, e.g. {@code /2026/11/hello}
 * @param commentsEnabled the per-content switch {@code comments_enabled} (SPEC §5.2)
 * @param format          the journalistic format of a post, e.g. {@code liveblog} (SPEC §5.2); null
 *                        for ordinary news items and pages
 */
public record ContentInfo(long id, String type, String title, String url, boolean commentsEnabled,
        String format) {

    /** Without a format, as before the format was part of this record. */
    public ContentInfo(long id, String type, String title, String url, boolean commentsEnabled) {
        this(id, type, title, url, commentsEnabled, null);
    }
}

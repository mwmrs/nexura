package de.mwmrs.nexura.plugin.content;

/**
 * Content that the current visitor sees in the admin.
 *
 * @param type   {@code post} or {@code page}
 * @param status {@code draft}, {@code pending}, {@code published}, {@code private} …, as in the API
 * @param url    the site-relative permalink; reachable for guests only while the content is live
 * @param own    whether the visitor is the author
 * @param format the journalistic format of a post, e.g. {@code liveblog} (SPEC §5.2); null for
 *               ordinary news items and pages
 */
public record EditorialInfo(long id, String type, String title, String status, String url, boolean own,
        String format) {

    /** Without a format, as before the format was part of this record. */
    public EditorialInfo(long id, String type, String title, String status, String url, boolean own) {
        this(id, type, title, status, url, own, null);
    }
}

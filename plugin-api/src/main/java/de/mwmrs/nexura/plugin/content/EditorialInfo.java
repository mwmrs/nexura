package de.mwmrs.nexura.plugin.content;

/**
 * Content that the current visitor sees in the admin.
 *
 * @param type   {@code post} or {@code page}
 * @param status {@code draft}, {@code pending}, {@code published}, {@code private} …, as in the API
 * @param url    the site-relative permalink; reachable for guests only while the content is live
 * @param own    whether the visitor is the author
 */
public record EditorialInfo(long id, String type, String title, String status, String url, boolean own) {
}

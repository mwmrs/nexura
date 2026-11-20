package de.mwmrs.nexura.importer.wp;

/**
 * A comment ({@code wp_comments}).
 *
 * @param parent   {@code comment_parent}, 0 for top-level comments
 * @param userId   {@code user_id}, 0 for guests
 * @param date     {@code comment_date} in the site's time zone, as text
 * @param dateGmt  {@code comment_date_gmt} as text
 * @param approved {@code comment_approved}: {@code 1}, {@code 0}, {@code spam}, {@code trash} or {@code post-trashed}
 * @param type     {@code comment_type}: {@code comment} (or empty in old versions), {@code pingback}, {@code trackback} …
 */
public record WpComment(
        long id,
        long postId,
        long parent,
        long userId,
        String author,
        String authorEmail,
        String authorUrl,
        String date,
        String dateGmt,
        String content,
        String approved,
        String type) {
}

package de.mwmrs.nexura.importer.wp;

/**
 * A post or page ({@code wp_posts}).
 *
 * @param name      {@code post_name}, the (percent-encoded) slug; empty for many drafts
 * @param date      {@code post_date} in the site's time zone, as text
 * @param dateGmt   {@code post_date_gmt} as text ({@code 0000-00-00 …} for unsaved drafts)
 * @param thumbnail {@code _thumbnail_id}, 0 if none
 */
public record WpContent(
        long id,
        String type,
        String status,
        String title,
        String name,
        String content,
        String excerpt,
        long author,
        long parent,
        int menuOrder,
        String password,
        String commentStatus,
        String date,
        String dateGmt,
        long thumbnail) {
}

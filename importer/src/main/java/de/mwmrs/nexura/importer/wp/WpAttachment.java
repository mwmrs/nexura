package de.mwmrs.nexura.importer.wp;

/**
 * An attachment ({@code wp_posts} of type {@code attachment}) with its file metadata.
 *
 * @param file     {@code _wp_attached_file}, relative to the uploads directory
 * @param metadata {@code _wp_attachment_metadata}, PHP-serialized, may be null
 * @param dateGmt  {@code post_date_gmt} as text
 */
public record WpAttachment(
        long id,
        String title,
        String mimeType,
        String file,
        String alt,
        String caption,
        long author,
        String dateGmt,
        String metadata) {
}

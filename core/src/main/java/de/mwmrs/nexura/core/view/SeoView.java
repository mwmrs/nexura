package de.mwmrs.nexura.core.view;

import de.mwmrs.nexura.core.media.ShareImage;
import io.quarkus.qute.TemplateData;

/**
 * Metadata for {@code <head>} with fallbacks applied (SPEC §8.3). {@code canonical} is absolute
 * and null where a page has none (search, errors); {@code type} is the OpenGraph type
 * ({@code article} or {@code website}); {@code image} is only set for public media on public
 * content; the times are ISO 8601 and only set for posts.
 */
@TemplateData
public record SeoView(String title, String description, String canonical, boolean noindex, String type,
        ShareImage image, String publishedIso, String modifiedIso) {

    /** A page that is not a post or page: front page, archives, search, errors. */
    public static SeoView page(String title, String description, String canonical, boolean noindex) {
        return new SeoView(title, description == null || description.isBlank() ? null : description, canonical,
                noindex, "website", null, null, null);
    }
}

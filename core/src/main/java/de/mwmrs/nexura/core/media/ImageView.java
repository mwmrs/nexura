package de.mwmrs.nexura.core.media;

import io.quarkus.qute.TemplateData;

/**
 * An image for templates (SPEC §10.5): {@code src} and {@code srcset} point to
 * {@code /media/…}, {@code width} and {@code height} are those of the original, so that the
 * browser reserves the space before the image arrives.
 *
 * @param srcset WebP variants narrower than the original plus the original itself
 * @param alt    alternative text; empty for a decorative image
 */
@TemplateData
public record ImageView(String src, String srcset, int width, int height, String alt) {

    /** The same image with the alternative text given in the document, if there is one. */
    public ImageView withAlt(String text) {
        return text == null || text.isBlank() ? this : new ImageView(src, srcset, width, height, text);
    }
}

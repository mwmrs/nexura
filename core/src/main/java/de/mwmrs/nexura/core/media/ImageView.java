package de.mwmrs.nexura.core.media;

import io.quarkus.qute.TemplateData;

/**
 * An image for templates (SPEC §10.5): {@code src} and {@code srcset} point to
 * {@code /media/…}, {@code width} and {@code height} are those of the original, so that the
 * browser reserves the space before the image arrives.
 *
 * @param srcset WebP variants narrower than the original plus the original itself
 * @param alt    alternative text; empty for a decorative image
 * @param altAi  the alternative text is an unchanged AI suggestion; themes point this out (#101)
 */
@TemplateData
public record ImageView(String src, String srcset, int width, int height, String alt, boolean altAi) {

    /**
     * The same image with the alternative text given in the document, if there is one. That text
     * was written by a person, so it carries no AI mark.
     */
    public ImageView withAlt(String text) {
        return text == null || text.isBlank() ? this : new ImageView(src, srcset, width, height, text, false);
    }
}

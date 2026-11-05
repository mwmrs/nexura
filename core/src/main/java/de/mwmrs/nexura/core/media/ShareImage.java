package de.mwmrs.nexura.core.media;

import io.quarkus.qute.TemplateData;

/**
 * An image for link previews ({@code og:image}): only public media, so crawlers and the
 * platforms that show the preview can fetch it. {@code alt} is empty without alternative text.
 */
@TemplateData
public record ShareImage(String url, int width, int height, String alt) {

    public ShareImage withUrl(String absolute) {
        return new ShareImage(absolute, width, height, alt);
    }
}

package de.mwmrs.nexura.core.view;

import io.quarkus.qute.TemplateData;

/**
 * The site as a whole (SPEC §10.5). {@code language} is a BCP 47 tag for {@code <html lang>},
 * {@code ogLocale} the same locale for {@code og:locale} (e.g. {@code de_DE}); {@code feedUrl}
 * is the RSS feed of all public posts.
 */
@TemplateData
public record SiteView(String title, String tagline, String language, String homeUrl, String ogLocale,
        String feedUrl) {
}

package de.mwmrs.nexura.core.view;

import io.quarkus.qute.TemplateData;

/** The site as a whole (SPEC §10.5). {@code language} is a BCP 47 tag for {@code <html lang>}. */
@TemplateData
public record SiteView(String title, String tagline, String language, String homeUrl) {
}

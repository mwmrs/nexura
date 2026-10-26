package de.mwmrs.nexura.core.view;

import io.quarkus.qute.TemplateData;

/** Metadata for {@code <head>} with fallbacks applied (SPEC §8.3). */
@TemplateData
public record SeoView(String title, String description, String canonical, boolean noindex) {
}

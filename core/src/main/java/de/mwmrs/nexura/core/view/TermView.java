package de.mwmrs.nexura.core.view;

import io.quarkus.qute.TemplateData;

/**
 * A category or tag; {@code count} is the number of posts the viewer may read, or 0 if not
 * counted. {@code feedUrl} is the RSS feed of a category, null for tags.
 */
@TemplateData
public record TermView(String taxonomy, String name, String slug, String url, String description, long count,
        String feedUrl) {
}

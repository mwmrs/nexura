package de.mwmrs.nexura.core.view;

import io.quarkus.qute.TemplateData;

/**
 * A category or tag; {@code count} is the number of posts the viewer may read, or 0 if not
 * counted (in a widget with a time window: only posts in it). {@code feedUrl} is the RSS feed of a
 * category, null for tags. {@code level} is the size in a cloud, 1 (small) to 5 (large), else 0.
 */
@TemplateData
public record TermView(String taxonomy, String name, String slug, String url, String description, long count,
        String feedUrl, int level) {
}

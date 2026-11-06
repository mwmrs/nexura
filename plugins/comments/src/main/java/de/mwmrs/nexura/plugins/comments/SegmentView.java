package de.mwmrs.nexura.plugins.comments;

import io.quarkus.qute.TemplateData;

/**
 * Text, or a link if {@code href} is set; both are escaped by the template.
 */
@TemplateData
public record SegmentView(String text, String href) {
}

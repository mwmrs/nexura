package de.mwmrs.nexura.plugins.liveblog;

import io.quarkus.qute.TemplateData;

/**
 * Text, or a link if {@code href} is set, bold and/or italic; text and address are escaped by the
 * template.
 */
@TemplateData
public record SegmentView(String text, String href, boolean strong, boolean em) {
}

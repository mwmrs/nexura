package de.mwmrs.nexura.plugins.liveblog;

import io.quarkus.qute.TemplateData;
import java.util.List;

/**
 * A line of a paragraph.
 */
@TemplateData
public record LineView(List<SegmentView> segments) {
}

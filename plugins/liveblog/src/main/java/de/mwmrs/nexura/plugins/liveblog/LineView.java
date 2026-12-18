package de.mwmrs.nexura.plugins.liveblog;

import io.quarkus.qute.TemplateData;
import java.util.List;

/**
 * A line of a paragraph or an item of a list.
 */
@TemplateData
public record LineView(List<SegmentView> segments) {
}

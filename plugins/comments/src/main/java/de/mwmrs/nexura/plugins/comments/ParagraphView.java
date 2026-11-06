package de.mwmrs.nexura.plugins.comments;

import io.quarkus.qute.TemplateData;
import java.util.List;

/**
 * A paragraph of a comment.
 */
@TemplateData
public record ParagraphView(List<LineView> lines) {
}

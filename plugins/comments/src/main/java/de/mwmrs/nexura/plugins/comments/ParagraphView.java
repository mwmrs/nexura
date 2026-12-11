package de.mwmrs.nexura.plugins.comments;

import de.mwmrs.nexura.plugin.text.Paragraph;
import io.quarkus.qute.TemplateData;
import java.util.List;

/**
 * A paragraph of a comment.
 */
@TemplateData
public record ParagraphView(List<LineView> lines) {

    /** The paragraphs of normalized comment text, as the partial renders them. */
    static List<ParagraphView> of(List<Paragraph> paragraphs) {
        return paragraphs.stream()
                .map(paragraph -> new ParagraphView(paragraph.lines().stream()
                        .map(line -> new LineView(line.segments().stream()
                                .map(segment -> new SegmentView(segment.text(), segment.href()))
                                .toList()))
                        .toList()))
                .toList();
    }
}

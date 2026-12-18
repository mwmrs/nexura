package de.mwmrs.nexura.plugins.liveblog;

import de.mwmrs.nexura.plugin.text.Markup;
import io.quarkus.qute.TemplateData;
import java.util.List;

/**
 * A block of an entry: a paragraph whose lines are separated by line breaks, or a list with one
 * item per line.
 */
@TemplateData
public record BlockView(boolean list, List<LineView> lines) {

    /** The blocks of an entry's text, as the partial renders them. */
    static List<BlockView> of(List<Markup.Block> blocks) {
        return blocks.stream()
                .map(block -> new BlockView(block.list(), block.lines().stream()
                        .map(line -> new LineView(line.segments().stream()
                                .map(segment -> new SegmentView(segment.text(), segment.href(), segment.strong(),
                                        segment.em()))
                                .toList()))
                        .toList()))
                .toList();
    }
}

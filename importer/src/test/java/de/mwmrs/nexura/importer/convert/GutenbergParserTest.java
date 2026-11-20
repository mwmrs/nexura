package de.mwmrs.nexura.importer.convert;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class GutenbergParserTest {

    @Test
    void parsesNestedSelfClosingAndFreeform() {
        List<Block> blocks = GutenbergParser.parse("""
                vorher
                <!-- wp:columns {"align":"wide"} --><div><!-- wp:column --><div><!-- wp:paragraph --><p>a</p><!-- /wp:paragraph --></div><!-- /wp:column --></div><!-- /wp:columns -->
                <!-- wp:latest-posts {"postsToShow":3} /-->
                <!-- wp:my-plugin/box {"x":"} \\u002d\\u002d>"} --><p>b</p><!-- /wp:my-plugin/box -->""");
        assertEquals(List.of("core/freeform", "core/columns", "core/latest-posts", "my-plugin/box"),
                blocks.stream().map(Block::name).toList());
        Block columns = blocks.get(1);
        assertEquals("wide", columns.attrs().get("align").asText());
        Block paragraph = columns.innerBlocks().getFirst().innerBlocks().getFirst();
        assertEquals("<p>a</p>", paragraph.innerHtml());
        assertEquals("<div><div><p>a</p></div></div>", columns.fullHtml());
        assertEquals("<p>b</p>", blocks.get(3).innerHtml());
    }

    @Test
    void toleratesBrokenNesting() {
        List<Block> blocks = GutenbergParser.parse("<!-- /wp:paragraph --><!-- wp:group --><!-- wp:paragraph --><p>x</p>");
        assertEquals(1, blocks.size());
        assertEquals("core/group", blocks.getFirst().name());
        assertEquals("<p>x</p>", blocks.getFirst().innerBlocks().getFirst().innerHtml());
    }

    @Test
    void limitsDepth() {
        String deep = "<!-- wp:group -->".repeat(GutenbergParser.MAX_DEPTH + 5) + "<p>x</p>";
        Block block = GutenbergParser.parse(deep).getFirst();
        int depth = 1;
        while (!block.innerBlocks().isEmpty()) {
            block = block.innerBlocks().getFirst();
            depth++;
        }
        assertEquals(GutenbergParser.MAX_DEPTH, depth);
    }
}

package de.mwmrs.nexura.importer.convert;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;

/**
 * One Gutenberg block (or a run of classic HTML, named {@code core/freeform}).
 *
 * @param name         block name with namespace, e.g. {@code core/image}
 * @param attrs        the JSON attributes of the block comment (empty object if none)
 * @param innerBlocks  nested blocks
 * @param innerContent the block's own HTML pieces; {@code null} marks where an inner block sits
 */
public record Block(String name, ObjectNode attrs, List<Block> innerBlocks, List<String> innerContent) {

    public static final String FREEFORM = "core/freeform";

    /** The block's own HTML without its inner blocks. */
    public String innerHtml() {
        StringBuilder html = new StringBuilder();
        innerContent.stream().filter(s -> s != null).forEach(html::append);
        return html.toString();
    }

    /** The complete HTML with the inner blocks' HTML in place, as WordPress renders static blocks. */
    public String fullHtml() {
        StringBuilder html = new StringBuilder();
        int inner = 0;
        for (String piece : innerContent) {
            if (piece != null) {
                html.append(piece);
            } else if (inner < innerBlocks.size()) {
                html.append(innerBlocks.get(inner++).fullHtml());
            }
        }
        return html.toString();
    }

    /** Short name without the {@code core/} namespace. */
    public String shortName() {
        return name.startsWith("core/") ? name.substring(5) : name;
    }
}

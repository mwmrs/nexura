package de.mwmrs.nexura.core.render;

import io.quarkus.qute.RawString;
import io.quarkus.qute.TemplateData;
import java.util.Map;

/**
 * Data for a block partial {@code blocks/<type>.html} (SPEC §7.2).
 *
 * @param type    node type, e.g. {@code heading}
 * @param classes stable CSS classes ({@code nx-block nx-block-heading nx-align-wide …})
 * @param content rendered children, already escaped
 * @param attrs   checked attribute values; partials output them with normal (escaping) expressions
 */
@TemplateData
public record BlockView(String type, String classes, RawString content, Map<String, Object> attrs) {

    public BlockView {
        attrs = Map.copyOf(attrs);
    }
}

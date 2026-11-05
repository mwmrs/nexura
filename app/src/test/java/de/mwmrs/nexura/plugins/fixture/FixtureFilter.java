package de.mwmrs.nexura.plugins.fixture;

import de.mwmrs.nexura.plugin.ContentRef;
import de.mwmrs.nexura.plugin.ContentRenderFilter;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Appends a paragraph to marked content, and a script block that the renderer must drop. */
@ApplicationScoped
public class FixtureFilter implements ContentRenderFilter {

    @Override
    @SuppressWarnings("unchecked")
    public Map<String, Object> filter(ContentRef content, Map<String, Object> document) {
        if (!Boolean.TRUE.equals(content.data().get("marked"))) {
            return document;
        }
        List<Object> blocks = new ArrayList<>((List<Object>) document.getOrDefault("content", List.of()));
        blocks.add(Map.of("type", "paragraph", "content", List.of(Map.of("type", "text", "text", "Vom Fixture-Filter"))));
        blocks.add(Map.of("type", "script", "attrs", Map.of("src", "https://evil.example/x.js")));
        document.put("content", blocks);
        return document;
    }
}

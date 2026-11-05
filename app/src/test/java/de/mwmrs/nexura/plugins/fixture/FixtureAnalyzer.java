package de.mwmrs.nexura.plugins.fixture;

import de.mwmrs.nexura.plugin.ContentAnalyzer;
import de.mwmrs.nexura.plugin.ContentSnapshot;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Map;

/** Counts characters; content titled with "[fixture]" is marked for the render filter. */
@ApplicationScoped
public class FixtureAnalyzer implements ContentAnalyzer {

    public static volatile boolean failing;

    @Override
    public int version() {
        return 2;
    }

    @Override
    public Map<String, Object> analyze(ContentSnapshot content) {
        if (failing) {
            throw new IllegalStateException("fixture analyzer fails on purpose");
        }
        return Map.of("chars", content.plainText().length(),
                "marked", content.title() != null && content.title().contains("[fixture]"));
    }
}

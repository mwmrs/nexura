package de.mwmrs.nexura.plugins.fixture;

import de.mwmrs.nexura.plugin.ContentDataContributor;
import de.mwmrs.nexura.plugin.ContentRef;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Map;

@ApplicationScoped
public class FixtureContentData implements ContentDataContributor {

    @Override
    public Map<String, Object> contribute(ContentRef content) {
        Object chars = content.data().get("chars");
        return chars == null ? Map.of() : Map.of("fixtureChars", chars, "undeclared", "dropped");
    }
}

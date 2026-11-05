package de.mwmrs.nexura.plugins.fixture;

import de.mwmrs.nexura.plugin.PageContext;
import de.mwmrs.nexura.plugin.PluginSettings;
import de.mwmrs.nexura.plugin.TemplateDataContributor;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Map;

@ApplicationScoped
public class FixturePageData implements TemplateDataContributor {

    private final PluginSettings settings;

    FixturePageData(PluginSettings settings) {
        this.settings = settings;
    }

    @Override
    public Map<String, Object> contribute(PageContext page) {
        String id = page.content() == null ? "-" : String.valueOf(page.content().id());
        return Map.of("fixtureBanner", settings.of("fixture").get("message") + ":" + page.template() + ":" + id);
    }
}

package de.mwmrs.nexura.plugins.fixture;

import de.mwmrs.nexura.plugin.widget.WidgetRequest;
import de.mwmrs.nexura.plugin.widget.WidgetType;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Map;
import java.util.Optional;

@ApplicationScoped
public class FixtureWidget implements WidgetType {

    @Override
    public String id() {
        return "fixture";
    }

    @Override
    public String settingsSchema() {
        return "{\"type\": \"object\", \"properties\": {\"message\": {\"type\": \"string\", \"default\": \"Gruß\"}},"
                + " \"additionalProperties\": false}";
    }

    @Override
    public String dataName() {
        return "fixture";
    }

    @Override
    public Optional<Object> data(WidgetRequest request, Map<String, Object> settings) {
        return Optional.of(Map.of("message", settings.get("message") + (request.viewer().signedIn() ? "!" : "")));
    }
}

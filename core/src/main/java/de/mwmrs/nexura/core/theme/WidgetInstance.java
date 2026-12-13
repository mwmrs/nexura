package de.mwmrs.nexura.core.theme;

import de.mwmrs.nexura.core.widget.Display;
import de.mwmrs.nexura.core.widget.WidgetType;
import java.util.HashMap;
import java.util.Map;

/**
 * A widget placed in a region, with validated settings (SPEC §10.6). {@code id} is unique per page.
 *
 * @param settingsFrom widget setting → theme setting that supplies its value
 */
public record WidgetInstance(String id, String region, WidgetType type, Map<String, Object> settings,
        Map<String, String> settingsFrom, Display display) {

    public WidgetInstance {
        settings = Map.copyOf(settings);
        settingsFrom = Map.copyOf(settingsFrom);
    }

    /**
     * The settings with the values from the theme settings; a blank theme setting leaves the
     * preset. Without any value from there, this is {@link #settings()}.
     */
    public Map<String, Object> settings(Map<String, Object> themeSettings) {
        Map<String, Object> values = new HashMap<>(settings);
        settingsFrom.forEach((name, source) -> {
            if (themeSettings.get(source) instanceof String value && !value.isBlank()) {
                values.put(name, value.strip());
            }
        });
        return values.equals(settings) ? settings : Map.copyOf(values);
    }
}

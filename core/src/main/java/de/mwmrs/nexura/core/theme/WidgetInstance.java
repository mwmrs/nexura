package de.mwmrs.nexura.core.theme;

import de.mwmrs.nexura.core.widget.Display;
import de.mwmrs.nexura.core.widget.WidgetType;
import java.util.Map;

/** A widget placed in a region, with validated settings (SPEC §10.6). {@code id} is unique per page. */
public record WidgetInstance(String id, String region, WidgetType type, Map<String, Object> settings, Display display) {

    public WidgetInstance {
        settings = Map.copyOf(settings);
    }
}

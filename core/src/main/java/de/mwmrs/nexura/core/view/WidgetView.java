package de.mwmrs.nexura.core.view;

import io.quarkus.qute.TemplateData;
import java.util.Map;

/**
 * A widget instance in a widget partial: type, unique ID, validated settings and, if the instance
 * links to more of what it shows (e.g. the category archive), that address, otherwise null
 * (SPEC §10.5).
 */
@TemplateData
public record WidgetView(String type, String id, Map<String, Object> settings, String moreUrl) {

    public WidgetView {
        settings = Map.copyOf(settings);
    }
}

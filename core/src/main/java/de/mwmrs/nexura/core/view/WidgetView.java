package de.mwmrs.nexura.core.view;

import io.quarkus.qute.TemplateData;
import java.util.Map;

/** A widget instance in a widget partial: type, unique ID and validated settings (SPEC §10.5). */
@TemplateData
public record WidgetView(String type, String id, Map<String, Object> settings) {

    public WidgetView {
        settings = Map.copyOf(settings);
    }
}

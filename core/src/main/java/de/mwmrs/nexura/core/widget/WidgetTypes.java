package de.mwmrs.nexura.core.widget;

import de.mwmrs.nexura.core.plugin.PluginExtensions;
import de.mwmrs.nexura.core.plugin.PluginStates;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * All widget types known to the application, by ID: the built-in ones and those of plugins
 * (SPEC §12), whatever their state, so that validating a theme does not depend on it.
 */
@ApplicationScoped
public class WidgetTypes {

    private final Map<String, WidgetType> types;

    WidgetTypes(Instance<WidgetType> types, PluginExtensions plugins, PluginStates states) {
        Map<String, WidgetType> byId = new HashMap<>();
        types.forEach(type -> add(byId, type));
        plugins.widgetTypes().forEach(type -> add(byId, new PluginWidgetAdapter(type.plugin(), type.value(), states)));
        this.types = Map.copyOf(byId);
    }

    public Optional<WidgetType> find(String id) {
        return Optional.ofNullable(types.get(id));
    }

    private static void add(Map<String, WidgetType> types, WidgetType type) {
        if (types.putIfAbsent(type.id(), type) != null) {
            throw new IllegalStateException("Widget type " + type.id() + " is defined twice");
        }
    }
}

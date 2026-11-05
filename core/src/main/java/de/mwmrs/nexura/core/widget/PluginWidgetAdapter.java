package de.mwmrs.nexura.core.widget;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.mwmrs.nexura.core.plugin.PluginDescriptor;
import de.mwmrs.nexura.core.plugin.PluginException;
import de.mwmrs.nexura.core.plugin.PluginStates;
import de.mwmrs.nexura.core.schema.SettingsSchema;
import de.mwmrs.nexura.core.view.ViewMapper;
import java.util.Map;
import java.util.Optional;
import org.jboss.logging.Logger;

/** A plugin's widget type (SPEC §12) as a widget type of the application; hidden while the plugin is disabled. */
final class PluginWidgetAdapter implements WidgetType {

    private static final Logger LOG = Logger.getLogger(PluginWidgetAdapter.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    private final PluginDescriptor plugin;
    private final de.mwmrs.nexura.plugin.widget.WidgetType type;
    private final PluginStates states;
    private final SettingsSchema schema;

    PluginWidgetAdapter(PluginDescriptor plugin, de.mwmrs.nexura.plugin.widget.WidgetType type, PluginStates states) {
        this.plugin = plugin;
        this.type = type;
        this.states = states;
        try {
            this.schema = SettingsSchema.of(JSON.readTree(type.settingsSchema()));
        } catch (JsonProcessingException | RuntimeException e) {
            throw new PluginException("Plugin " + plugin.id() + ": widget type " + type.id()
                    + " has an invalid settings schema", e);
        }
    }

    @Override
    public String id() {
        return type.id();
    }

    @Override
    public SettingsSchema settingsSchema() {
        return schema;
    }

    @Override
    public String dataName() {
        return type.dataName();
    }

    @Override
    public Optional<Object> data(WidgetContext context, Map<String, Object> settings) {
        if (!states.enabled(plugin.id())) {
            return Optional.empty();
        }
        try {
            return type.data(new de.mwmrs.nexura.plugin.widget.WidgetRequest(ViewMapper.pluginViewer(context.viewer()),
                    context.currentPath()), settings);
        } catch (RuntimeException e) {
            LOG.errorf(e, "Plugin %s: widget %s failed", plugin.id(), type.id());
            return Optional.empty();
        }
    }
}

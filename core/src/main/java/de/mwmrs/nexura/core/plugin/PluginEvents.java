package de.mwmrs.nexura.core.plugin;

import de.mwmrs.nexura.plugin.ForPlugin;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import org.jboss.logging.Logger;

/**
 * Delivers plugin events (SPEC §12) once to every enabled plugin. Plugin observers run after the
 * commit ({@link PluginExtensions#validate} enforces that); an observer that fails is logged and
 * cannot affect the change or other plugins.
 */
@ApplicationScoped
public class PluginEvents {

    private static final Logger LOG = Logger.getLogger(PluginEvents.class);

    private final PluginRegistry registry;
    private final PluginStates states;
    private final Event<Object> events;

    PluginEvents(PluginRegistry registry, PluginStates states, Event<Object> events) {
        this.registry = registry;
        this.states = states;
        this.events = events;
    }

    public void fire(Object event) {
        for (PluginDescriptor plugin : registry.all()) {
            if (!states.enabled(plugin.id())) {
                continue;
            }
            try {
                events.select(ForPlugin.Literal.of(plugin.id())).fire(event);
            } catch (RuntimeException e) {
                // Only without a transaction do AFTER_SUCCESS observers run (and fail) right here.
                LOG.errorf(e, "Plugin %s failed to handle %s", plugin.id(), event.getClass().getSimpleName());
            }
        }
    }
}

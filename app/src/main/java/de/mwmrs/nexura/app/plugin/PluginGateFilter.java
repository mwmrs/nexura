package de.mwmrs.nexura.app.plugin;

import de.mwmrs.nexura.app.web.Problem;
import de.mwmrs.nexura.core.plugin.PluginDescriptor;
import de.mwmrs.nexura.core.plugin.PluginRegistry;
import de.mwmrs.nexura.core.plugin.PluginStates;
import jakarta.inject.Provider;
import jakarta.inject.Singleton;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.Response;
import java.util.Optional;
import org.jboss.logging.Logger;
import org.jboss.resteasy.reactive.server.ServerRequestFilter;
import org.jboss.resteasy.reactive.server.SimpleResourceInfo;

/**
 * Endpoints of plugins (SPEC §12) answer 404 while their plugin is disabled, and always when
 * their path is not under {@code /api/v1/plugins/<own id>/}. The plugin is found by the class of
 * the matched resource, so the plugin management at {@code /api/v1/plugins/{id}} is never affected.
 */
@Singleton
public class PluginGateFilter {

    private static final Logger LOG = Logger.getLogger(PluginGateFilter.class);
    public static final String API_ROOT = "/api/v1/plugins/";

    private final PluginRegistry registry;
    // Filters are created at static init; the states need the database.
    private final Provider<PluginStates> states;

    PluginGateFilter(PluginRegistry registry, Provider<PluginStates> states) {
        this.registry = registry;
        this.states = states;
    }

    @ServerRequestFilter
    public Optional<Response> gate(SimpleResourceInfo resource) {
        Class<?> type = resource.getResourceClass();
        if (type == null) {
            return Optional.empty();
        }
        Optional<PluginDescriptor> plugin = registry.owner(type);
        if (plugin.isEmpty()) {
            return Optional.empty();
        }
        Path path = type.getAnnotation(Path.class);
        String root = path == null ? "" : path.value().startsWith("/") ? path.value() : "/" + path.value();
        if (!root.startsWith(API_ROOT + plugin.get().id() + "/")) {
            LOG.errorf("Plugin %s: resource %s is not under %s%s/; refused", plugin.get().id(), type.getName(),
                    API_ROOT, plugin.get().id());
            return notFound();
        }
        return states.get().enabled(plugin.get().id()) ? Optional.empty() : notFound();
    }

    private static Optional<Response> notFound() {
        return Optional.of(Response.status(404).type(Problem.MEDIA_TYPE).entity(Problem.of(404, "Not Found")).build());
    }
}

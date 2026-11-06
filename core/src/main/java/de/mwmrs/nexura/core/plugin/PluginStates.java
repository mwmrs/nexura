package de.mwmrs.nexura.core.plugin;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.cache.SiteChanged;
import de.mwmrs.nexura.core.schema.SettingsSchema;
import de.mwmrs.nexura.plugin.PluginSettings;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.qute.Engine;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jboss.logging.Logger;

/**
 * Whether each plugin is enabled and its settings, from the table {@code plugin}. Held in
 * memory (one application instance, like the render cache) and reloaded after every change.
 * A plugin without a row uses its descriptor's defaults.
 */
@ApplicationScoped
public class PluginStates implements PluginSettings {

    private static final Logger LOG = Logger.getLogger(PluginStates.class);

    /** The current state of one plugin; {@code settings} validated, defaults applied. */
    public record State(boolean enabled, long version, Map<String, Object> settings) {
    }

    private final PluginRegistry registry;
    private final EntityManager entityManager;
    private final Engine engine;
    private final ObjectMapper json;
    private final Event<SiteChanged> siteChanged;
    private volatile Map<String, State> states;

    PluginStates(PluginRegistry registry, EntityManager entityManager, Engine engine, ObjectMapper json,
            Event<SiteChanged> siteChanged) {
        this.siteChanged = siteChanged;
        this.registry = registry;
        this.entityManager = entityManager;
        this.engine = engine;
        this.json = json;
    }

    public boolean enabled(String pluginId) {
        State state = states().get(pluginId);
        return state != null && state.enabled();
    }

    public State state(String pluginId) {
        State state = states().get(pluginId);
        if (state == null) {
            throw new IllegalArgumentException("Unknown plugin " + pluginId);
        }
        return state;
    }

    /** Admin pages of the enabled plugins that the role may see, ordered by plugin ID. */
    public List<PluginPage> adminPages(Role role) {
        return registry.all().stream()
                .filter(plugin -> enabled(plugin.id()))
                .flatMap(plugin -> plugin.adminPages().stream()
                        .filter(page -> page.roles().contains(role))
                        .map(page -> new PluginPage(plugin.id(), page.path(), page.title(), page.component(),
                                page.tile())))
                .toList();
    }

    @Override
    public Map<String, Object> of(String pluginId) {
        return state(pluginId).settings();
    }

    /** Creates the missing rows with the descriptors' defaults; existing rows stay as they are. */
    @Transactional
    public void createMissing() {
        for (PluginDescriptor plugin : registry.all()) {
            entityManager.createNativeQuery("INSERT INTO plugin (id, enabled, settings) VALUES (?1, ?2, '{}'::jsonb)"
                            + " ON CONFLICT (id) DO NOTHING")
                    .setParameter(1, plugin.id())
                    .setParameter(2, plugin.enabledByDefault())
                    .executeUpdate();
        }
        states = null;
    }

    void changed(@Observes(during = TransactionPhase.AFTER_SUCCESS) PluginsChanged event) {
        states = null;
        // Partials of a disabled plugin resolve to nothing; located templates are cached.
        engine.clearTemplates();
        // After the reset, so that no page rendered with the old state stays in the render cache
        // (the order of after-commit observers is not fixed). Outside a transaction it empties at once.
        siteChanged.fire(new SiteChanged("plugin " + event.pluginId() + " changed"));
    }

    private Map<String, State> states() {
        Map<String, State> current = states;
        if (current == null) {
            current = load();
            states = current;
        }
        return current;
    }

    private Map<String, State> load() {
        Map<String, Plugin> rows = new HashMap<>();
        // Also called from rendering and background work, so it brings its own transaction if needed.
        QuarkusTransaction.joiningExisting().run(() -> {
            List<Plugin> found = entityManager.createQuery("select p from Plugin p", Plugin.class).getResultList();
            found.forEach(row -> {
                rows.put(row.id, row);
                entityManager.detach(row);
            });
        });
        Map<String, State> result = new HashMap<>();
        for (PluginDescriptor plugin : registry.all()) {
            Plugin row = rows.get(plugin.id());
            boolean enabled = row == null ? plugin.enabledByDefault() : row.enabled;
            result.put(plugin.id(), new State(enabled, row == null ? 0 : row.version,
                    settings(plugin, row == null ? null : row.settings)));
        }
        return Map.copyOf(result);
    }

    private Map<String, Object> settings(PluginDescriptor plugin, JsonNode stored) {
        SettingsSchema.Result result = plugin.settings().validate(stored);
        if (result.valid()) {
            return result.values();
        }
        // A newer plugin version may have changed its schema: fall back to the defaults.
        LOG.warnf("Stored settings of plugin %s no longer match its schema (%s); using the defaults",
                plugin.id(), String.join("; ", result.errors()));
        return plugin.settings().validate(json.createObjectNode()).values();
    }
}

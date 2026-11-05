package de.mwmrs.nexura.core.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.auth.AuthService;
import de.mwmrs.nexura.core.auth.Client;
import de.mwmrs.nexura.core.auth.CurrentSession;
import de.mwmrs.nexura.core.auth.IpHasher;
import de.mwmrs.nexura.core.auth.SecurityEvents;
import de.mwmrs.nexura.core.auth.SecurityEvents.Type;
import de.mwmrs.nexura.core.cache.SiteChanged;
import de.mwmrs.nexura.core.editing.InvalidInputException;
import de.mwmrs.nexura.core.editing.StaleVersionException;
import de.mwmrs.nexura.core.editing.Violation;
import de.mwmrs.nexura.core.plugin.Plugin;
import de.mwmrs.nexura.core.plugin.PluginDescriptor;
import de.mwmrs.nexura.core.plugin.PluginRegistry;
import de.mwmrs.nexura.core.plugin.PluginStates;
import de.mwmrs.nexura.core.plugin.PluginsChanged;
import de.mwmrs.nexura.core.schema.SettingsSchema;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * Plugin management for the admin (SPEC §12, §14): list, enable or disable and change settings.
 * Admins only. Enabling or disabling needs a fresh re-authentication; every change is recorded
 * in the audit log, empties the render cache and reloads the plugin states after commit.
 */
@ApplicationScoped
public class PluginManager {

    private final PluginRegistry registry;
    private final PluginStates states;
    private final EntityManager entityManager;
    private final AuthService auth;
    private final SecurityEvents events;
    private final IpHasher ipHasher;
    private final ObjectMapper json;
    private final Clock clock;
    private final Event<PluginsChanged> pluginsChanged;
    private final Event<SiteChanged> siteChanged;

    PluginManager(PluginRegistry registry, PluginStates states, EntityManager entityManager, AuthService auth,
            SecurityEvents events, IpHasher ipHasher, ObjectMapper json, Clock clock,
            Event<PluginsChanged> pluginsChanged, Event<SiteChanged> siteChanged) {
        this.registry = registry;
        this.states = states;
        this.entityManager = entityManager;
        this.auth = auth;
        this.events = events;
        this.ipHasher = ipHasher;
        this.json = json;
        this.clock = clock;
        this.pluginsChanged = pluginsChanged;
        this.siteChanged = siteChanged;
    }

    public PluginList list(CurrentSession actor) {
        requireAdmin(actor);
        return new PluginList(registry.all().stream().map(this::detail).toList());
    }

    public PluginDetail get(CurrentSession actor, String id) {
        requireAdmin(actor);
        return detail(descriptor(id));
    }

    /** Saves state and settings; unchanged input changes nothing. */
    @Transactional
    public PluginDetail update(CurrentSession actor, String id, long expectedVersion, PluginInput input,
            Client client) {
        requireAdmin(actor);
        PluginDescriptor plugin = descriptor(id);
        Plugin row = entityManager.find(Plugin.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (row == null) {
            row = new Plugin();
            row.id = id;
            row.enabled = plugin.enabledByDefault();
            entityManager.persist(row);
        }
        if (row.version != expectedVersion) {
            throw new StaleVersionException();
        }
        if (input.enabled() == null) {
            throw new InvalidInputException("enabled", "is required");
        }
        boolean toggled = input.enabled() != row.enabled;
        if (toggled) {
            auth.requireFreshReauth(actor);
        }
        Map<String, Object> current = states.state(id).settings();
        Map<String, Object> settings = settings(plugin.settings(), input.settings());
        Set<String> changedKeys = new TreeSet<>();
        Set<String> keys = new TreeSet<>(current.keySet());
        keys.addAll(settings.keySet());
        keys.stream().filter(key -> !Objects.equals(current.get(key), settings.get(key))).forEach(changedKeys::add);
        if (!toggled && changedKeys.isEmpty()) {
            return detail(plugin, row.enabled, current, row.version);
        }

        row.enabled = input.enabled();
        row.settings = json.valueToTree(settings);
        row.version++;
        row.updatedAt = OffsetDateTime.now(clock);
        row.updatedBy = actor.userId();
        entityManager.flush();
        String ipHash = ipHasher.hash(client.ip());
        if (toggled) {
            events.record(row.enabled ? Type.PLUGIN_ENABLED : Type.PLUGIN_DISABLED, actor.userId(), ipHash,
                    Map.of("plugin", id));
        }
        if (!changedKeys.isEmpty()) {
            events.record(Type.PLUGIN_SETTINGS_CHANGED, actor.userId(), ipHash,
                    Map.of("plugin", id, "settings", List.copyOf(changedKeys)));
        }
        pluginsChanged.fire(new PluginsChanged(id, toggled && row.enabled));
        siteChanged.fire(new SiteChanged("plugin " + id + " changed"));
        return detail(plugin, row.enabled, settings, row.version);
    }

    // Internals

    private PluginDescriptor descriptor(String id) {
        return registry.find(id).orElseThrow(() -> new UnknownRecordException("plugin"));
    }

    private Map<String, Object> settings(SettingsSchema schema, JsonNode input) {
        SettingsSchema.Result result = schema.validate(input == null || input.isNull() ? json.createObjectNode()
                : input);
        if (!result.valid()) {
            throw new InvalidInputException(result.problems().stream()
                    .map(problem -> new Violation(problem.name() == null ? "settings" : "settings." + problem.name(),
                            problem.message()))
                    .toList());
        }
        return new LinkedHashMap<>(result.values());
    }

    private PluginDetail detail(PluginDescriptor plugin) {
        PluginStates.State state = states.state(plugin.id());
        return detail(plugin, state.enabled(), state.settings(), state.version());
    }

    private static PluginDetail detail(PluginDescriptor plugin, boolean enabled, Map<String, Object> settings,
            long version) {
        return new PluginDetail(plugin.id(), plugin.name(), plugin.version(), plugin.description(), enabled,
                Map.copyOf(settings), plugin.settingsSchema(), version);
    }

    private static void requireAdmin(CurrentSession actor) {
        if (actor == null || actor.role() != Role.ADMIN) {
            throw new ActionForbiddenException("manage plugins");
        }
    }
}

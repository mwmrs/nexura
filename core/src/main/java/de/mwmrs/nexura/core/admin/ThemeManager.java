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
import de.mwmrs.nexura.core.editing.InvalidInputException;
import de.mwmrs.nexura.core.editing.StaleVersionException;
import de.mwmrs.nexura.core.editing.Violation;
import de.mwmrs.nexura.core.schema.SettingsSchema;
import de.mwmrs.nexura.core.setting.Setting;
import de.mwmrs.nexura.core.theme.Theme;
import de.mwmrs.nexura.core.theme.ThemeCatalog;
import de.mwmrs.nexura.core.theme.ThemeException;
import de.mwmrs.nexura.core.theme.ThemeRegistry;
import de.mwmrs.nexura.core.theme.ThemeState;
import de.mwmrs.nexura.core.theme.ThemesChanged;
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
 * Theme management for the admin (SPEC §10.4, §14): list the themes, activate one and change
 * their settings. Admins only. Activating needs a fresh re-authentication; every change is
 * recorded in the audit log. Changes to the active theme reload it after commit and empty the
 * render cache ({@link ThemesChanged}).
 */
@ApplicationScoped
public class ThemeManager {

    static final String ACTIVE_SETTING = "theme.active";

    private final ThemeRegistry themes;
    private final EntityManager entityManager;
    private final AuthService auth;
    private final SecurityEvents events;
    private final IpHasher ipHasher;
    private final ObjectMapper json;
    private final Clock clock;
    private final Event<ThemesChanged> themesChanged;

    ThemeManager(ThemeRegistry themes, EntityManager entityManager, AuthService auth, SecurityEvents events,
            IpHasher ipHasher, ObjectMapper json, Clock clock, Event<ThemesChanged> themesChanged) {
        this.themes = themes;
        this.entityManager = entityManager;
        this.auth = auth;
        this.events = events;
        this.ipHasher = ipHasher;
        this.json = json;
        this.clock = clock;
        this.themesChanged = themesChanged;
    }

    public ThemeList list(CurrentSession actor) {
        requireAdmin(actor);
        String active = themes.active().name();
        return new ThemeList(themes.names().stream().map(name -> detail(name, active)).toList());
    }

    public ThemeDetail get(CurrentSession actor, String name) {
        requireAdmin(actor);
        requireExists(name);
        return detail(name, themes.active().name());
    }

    /** Makes the theme the active one; an invalid theme is refused, the active one changes nothing. */
    @Transactional
    public ThemeDetail activate(CurrentSession actor, ThemeActivation input, Client client) {
        requireAdmin(actor);
        String name = input.name();
        if (name == null || name.isBlank()) {
            throw new InvalidInputException("name", "is required");
        }
        requireExists(name);
        Theme theme = valid(name, "name");
        String previous = themes.active().name();
        if (name.equals(previous)) {
            return detail(name, previous);
        }
        auth.requireFreshReauth(actor);

        Setting setting = entityManager.find(Setting.class, ACTIVE_SETTING, LockModeType.PESSIMISTIC_WRITE);
        boolean created = setting == null;
        if (created) {
            setting = new Setting();
            setting.key = ACTIVE_SETTING;
        }
        setting.value = json.getNodeFactory().textNode(name);
        setting.updatedBy = actor.userId();
        if (created) {
            // Only now: the INSERT takes the values the entity has here.
            entityManager.persist(setting);
        }
        entityManager.flush();
        events.record(Type.THEME_ACTIVATED, actor.userId(), ipHasher.hash(client.ip()),
                Map.of("theme", name, "previous", previous));
        themesChanged.fire(new ThemesChanged(name));
        ThemeState state = entityManager.find(ThemeState.class, name);
        return detail(theme, true, state);
    }

    /** Saves the settings of a theme, active or not; unchanged input changes nothing. */
    @Transactional
    public ThemeDetail updateSettings(CurrentSession actor, String name, long expectedVersion,
            ThemeSettingsInput input, Client client) {
        requireAdmin(actor);
        requireExists(name);
        Theme theme = valid(name, "settings");
        ThemeState row = entityManager.find(ThemeState.class, name, LockModeType.PESSIMISTIC_WRITE);
        if (row == null) {
            row = new ThemeState();
            row.name = name;
            row.updatedAt = OffsetDateTime.now(clock);
            entityManager.persist(row);
        }
        if (row.version != expectedVersion) {
            throw new StaleVersionException();
        }
        boolean active = name.equals(themes.active().name());
        Map<String, Object> current = ThemeRegistry.settings(theme, row.settings);
        Map<String, Object> settings = settings(theme.settingsSchema(), input.settings());
        Set<String> keys = new TreeSet<>(current.keySet());
        keys.addAll(settings.keySet());
        Set<String> changedKeys = new TreeSet<>();
        keys.stream().filter(key -> !Objects.equals(current.get(key), settings.get(key))).forEach(changedKeys::add);
        if (changedKeys.isEmpty()) {
            return detail(theme, active, row);
        }

        row.settings = json.valueToTree(settings);
        row.version++;
        row.updatedAt = OffsetDateTime.now(clock);
        row.updatedBy = actor.userId();
        entityManager.flush();
        events.record(Type.THEME_SETTINGS_CHANGED, actor.userId(), ipHasher.hash(client.ip()),
                Map.of("theme", name, "settings", List.copyOf(changedKeys)));
        if (active) {
            themesChanged.fire(new ThemesChanged(name));
        }
        return detail(theme, active, row);
    }

    // Internals

    private void requireExists(String name) {
        if (!themes.exists(name)) {
            throw new UnknownRecordException("theme");
        }
    }

    private Theme valid(String name, String field) {
        try {
            return themes.load(name);
        } catch (ThemeException e) {
            throw new InvalidInputException(e.errors().stream().map(error -> new Violation(field, error)).toList());
        }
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

    private ThemeDetail detail(String name, String active) {
        ThemeState state = entityManager.find(ThemeState.class, name);
        try {
            return detail(themes.load(name), name.equals(active), state);
        } catch (ThemeException e) {
            return new ThemeDetail(name, name, null, ThemeCatalog.BUILT_IN.contains(name), name.equals(active),
                    e.errors(), Map.of(), json.createObjectNode(), state == null ? 0 : state.version);
        }
    }

    private static ThemeDetail detail(Theme theme, boolean active, ThemeState state) {
        Map<String, Object> settings = ThemeRegistry.settings(theme, state == null ? null : state.settings);
        return new ThemeDetail(theme.name(), theme.title(), theme.version(), !theme.files().installed(), active,
                List.of(), Map.copyOf(settings), theme.settingsSchema().json(), state == null ? 0 : state.version);
    }

    private static void requireAdmin(CurrentSession actor) {
        if (actor == null || actor.role() != Role.ADMIN) {
            throw new ActionForbiddenException("manage themes");
        }
    }
}

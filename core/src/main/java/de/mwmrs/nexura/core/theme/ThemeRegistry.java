package de.mwmrs.nexura.core.theme;

import com.fasterxml.jackson.databind.JsonNode;
import de.mwmrs.nexura.core.cache.SiteChanged;
import de.mwmrs.nexura.core.config.NexuraConfig;
import de.mwmrs.nexura.core.schema.SettingsSchema;
import de.mwmrs.nexura.core.setting.SettingsService;
import de.mwmrs.nexura.core.widget.WidgetTypes;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.qute.Engine;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.enterprise.inject.Instance;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jboss.logging.Logger;

/**
 * Holds the active theme (setting {@code theme.active}) with its saved settings (table
 * {@code theme}). Themes are built in or installed below {@code nexura.themes.dir}
 * ({@link ThemeCatalog}). An unknown theme name falls back to the default theme with a warning,
 * an invalid theme fails loudly, so an invalid active theme stops the application at startup.
 *
 * <p>With {@code nexura.themes.dev-mode} the theme and its templates are reloaded on every
 * request (SPEC §10.4); {@code ProductionConfigGuard} forbids that in production.
 */
@ApplicationScoped
public class ThemeRegistry {

    public static final String DEFAULT = "default";

    private static final Logger LOG = Logger.getLogger(ThemeRegistry.class);

    private final SettingsService settings;
    private final WidgetTypes widgetTypes;
    private final Instance<Engine> engine;
    private final EntityManager entityManager;
    private final boolean devMode;
    private final ThemeCatalog catalog;
    private final Event<SiteChanged> siteChanged;
    private volatile Theme active;

    ThemeRegistry(SettingsService settings, WidgetTypes widgetTypes, Instance<Engine> engine,
            EntityManager entityManager, NexuraConfig config, Event<SiteChanged> siteChanged) {
        this.siteChanged = siteChanged;
        this.settings = settings;
        this.widgetTypes = widgetTypes;
        this.engine = engine;
        this.entityManager = entityManager;
        this.devMode = config.themes().devMode();
        this.catalog = new ThemeCatalog(Optional.of(config.themes().dir()));
    }

    public Theme active() {
        Theme theme = active;
        return theme != null ? theme : load(false);
    }

    /**
     * Loads the theme named in the settings with its saved settings, drops all cached templates
     * and empties the render cache.
     */
    public Theme activate() {
        return load(true);
    }

    private synchronized Theme load(boolean announce) {
        if (!announce && active != null) {
            return active;
        }
        // Also called while rendering or serving assets, so it brings its own transaction if needed.
        Theme theme = QuarkusTransaction.joiningExisting().call(() -> {
            String name = settings.site().activeTheme();
            Optional<ThemeFiles> files = catalog.locate(name);
            if (files.isEmpty()) {
                LOG.warnf("Theme %s not found, using %s", name, DEFAULT);
                name = DEFAULT;
                files = catalog.locate(DEFAULT);
            }
            Theme loaded = ThemeLoader.load(name, files.orElseThrow(), widgetTypes);
            return loaded.withSettings(savedSettings(loaded));
        });
        active = theme;
        engine.get().clearTemplates();
        // A reload after ThemesChanged needs no event: the observer has emptied the cache already.
        // Theme development reloads on every request and turns the render cache off instead.
        if (announce && !devMode) {
            siteChanged.fire(new SiteChanged("theme activated"));
        }
        LOG.infof("Active theme: %s %s", theme.name(), theme.version());
        return theme;
    }

    /** The names of all themes that can be activated, built-in ones first. */
    public List<String> names() {
        return catalog.names();
    }

    public boolean exists(String name) {
        return catalog.locate(name).isPresent();
    }

    /**
     * Loads and validates a theme without activating it; its settings are the defaults.
     *
     * @throws ThemeException if the theme does not exist or is invalid
     */
    public Theme load(String name) {
        ThemeFiles files = catalog.locate(name)
                .orElseThrow(() -> new ThemeException(name, List.of("theme.json not found")));
        return ThemeLoader.load(name, files, widgetTypes);
    }

    /** Called before each page is rendered; reloads only in theme development mode. */
    public Theme forRequest() {
        return devMode ? activate() : active();
    }

    /**
     * Stored settings checked against the theme's schema. Settings saved for an older version of
     * the theme that no longer match fall back to the defaults.
     */
    public static Map<String, Object> settings(Theme theme, JsonNode stored) {
        SettingsSchema.Result result = theme.settingsSchema().validate(stored);
        if (result.valid()) {
            return result.values();
        }
        LOG.warnf("Stored settings of theme %s no longer match its schema (%s); using the defaults",
                theme.name(), String.join("; ", result.errors()));
        return theme.settingsSchema().validate(null).values();
    }

    void changed(@Observes(during = TransactionPhase.AFTER_SUCCESS) ThemesChanged event) {
        // Reloaded on the next request, which reads the committed state.
        active = null;
        engine.get().clearTemplates();
        // After the reset, so that no page rendered with the old theme stays in the render cache.
        siteChanged.fire(new SiteChanged("theme " + event.theme() + " changed"));
    }

    private Map<String, Object> savedSettings(Theme theme) {
        ThemeState state = entityManager.find(ThemeState.class, theme.name());
        if (state == null) {
            return settings(theme, null);
        }
        entityManager.detach(state);
        return settings(theme, state.settings);
    }
}

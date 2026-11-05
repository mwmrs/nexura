package de.mwmrs.nexura.core.theme;

import de.mwmrs.nexura.core.cache.SiteChanged;
import de.mwmrs.nexura.core.config.NexuraConfig;
import de.mwmrs.nexura.core.setting.SettingsService;
import de.mwmrs.nexura.core.widget.WidgetTypes;
import io.quarkus.qute.Engine;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.inject.Instance;
import org.jboss.logging.Logger;

/**
 * Holds the active theme (setting {@code theme.active}). The default theme is built in; an
 * unknown theme name falls back to it with a warning, an invalid theme fails loudly.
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
    private final boolean devMode;
    private final Event<SiteChanged> siteChanged;
    private volatile Theme active;

    ThemeRegistry(SettingsService settings, WidgetTypes widgetTypes, Instance<Engine> engine, NexuraConfig config,
            Event<SiteChanged> siteChanged) {
        this.siteChanged = siteChanged;
        this.settings = settings;
        this.widgetTypes = widgetTypes;
        this.engine = engine;
        this.devMode = config.themes().devMode();
    }

    public Theme active() {
        Theme theme = active;
        return theme != null ? theme : activate();
    }

    /** Loads the theme named in the settings and drops all cached templates. */
    public synchronized Theme activate() {
        String name = settings.site().activeTheme();
        ThemeFiles files = ThemeFiles.classpath(name);
        if (!files.exists("theme.json")) {
            LOG.warnf("Theme %s not found, using %s", name, DEFAULT);
            name = DEFAULT;
            files = ThemeFiles.classpath(DEFAULT);
        }
        Theme theme = ThemeLoader.load(name, files, widgetTypes);
        active = theme;
        engine.get().clearTemplates();
        if (!devMode) {
            // Theme development reloads on every request and turns the render cache off instead.
            siteChanged.fire(new SiteChanged("theme activated"));
        }
        LOG.infof("Active theme: %s %s", theme.name(), theme.version());
        return theme;
    }

    /** Loads and validates a built-in theme without activating it. */
    public Theme load(String name) {
        return ThemeLoader.load(name, ThemeFiles.classpath(name), widgetTypes);
    }

    /** Called before each page is rendered; reloads only in theme development mode. */
    public Theme forRequest() {
        return devMode ? activate() : active();
    }
}

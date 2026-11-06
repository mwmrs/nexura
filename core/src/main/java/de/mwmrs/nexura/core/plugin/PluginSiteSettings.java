package de.mwmrs.nexura.core.plugin;

import de.mwmrs.nexura.core.setting.SettingsService;
import de.mwmrs.nexura.plugin.SiteSettingsInfo;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.ZoneId;
import java.util.Locale;

/** {@link SiteSettingsInfo} for plugins, read from the site settings. */
@ApplicationScoped
public class PluginSiteSettings implements SiteSettingsInfo {

    private final SettingsService settings;

    PluginSiteSettings(SettingsService settings) {
        this.settings = settings;
    }

    @Override
    public ZoneId timezone() {
        return settings.site().timezone();
    }

    @Override
    public Locale locale() {
        return settings.site().locale();
    }
}

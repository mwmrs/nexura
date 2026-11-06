package de.mwmrs.nexura.core.plugin;

import de.mwmrs.nexura.core.cache.SiteChanged;
import de.mwmrs.nexura.plugin.SiteCache;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;

/** {@link SiteCache} for plugins: fires {@link SiteChanged}; the render cache empties after commit. */
@ApplicationScoped
public class PluginSiteCache implements SiteCache {

    private final Event<SiteChanged> siteChanged;

    PluginSiteCache(Event<SiteChanged> siteChanged) {
        this.siteChanged = siteChanged;
    }

    @Override
    public void changed(String reason) {
        siteChanged.fire(new SiteChanged("plugin: " + reason));
    }
}

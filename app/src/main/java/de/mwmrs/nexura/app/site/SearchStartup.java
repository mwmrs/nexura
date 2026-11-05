package de.mwmrs.nexura.app.site;

import de.mwmrs.nexura.core.content.SearchIndex;
import de.mwmrs.nexura.core.setting.SettingsService;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Singleton;

/** Brings the search index to the language of {@code site.locale} at startup (SPEC §8.1). */
@Singleton
public class SearchStartup {

    void onStart(@Observes StartupEvent event, SearchIndex index, SettingsService settings) {
        index.sync(settings.site().locale());
    }
}

package de.mwmrs.nexura.app.site;

import de.mwmrs.nexura.core.theme.ThemeRegistry;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Singleton;

/** Loads the active theme at startup, so an invalid theme stops the application (SPEC §10.6). */
@Singleton
public class ThemeStartup {

    void onStart(@Observes StartupEvent event, ThemeRegistry themes) {
        themes.activate();
    }
}

package de.mwmrs.nexura.app.site;

import de.mwmrs.nexura.core.config.NexuraConfig;
import de.mwmrs.nexura.core.theme.ThemeRegistry;
import io.quarkus.runtime.LaunchMode;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Singleton;
import java.nio.file.Files;
import java.nio.file.Path;
import org.jboss.logging.Logger;

/**
 * Loads the active theme at startup, so an invalid theme stops the application (SPEC §10.6).
 * Warns in production if the folder of the installed themes is writable for the application:
 * it should be mounted read-only (SPEC §10.4).
 */
@Singleton
public class ThemeStartup {

    private static final Logger LOG = Logger.getLogger(ThemeStartup.class);

    void onStart(@Observes StartupEvent event, ThemeRegistry themes, NexuraConfig config) {
        Path dir = config.themes().dir();
        if (LaunchMode.current() == LaunchMode.NORMAL && Files.isDirectory(dir) && Files.isWritable(dir)) {
            LOG.warnf("The theme folder %s is writable; mount it read-only", dir);
        }
        themes.activate();
    }
}

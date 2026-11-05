package de.mwmrs.nexura.app.plugin;

import de.mwmrs.nexura.core.plugin.PluginExtensions;
import de.mwmrs.nexura.core.plugin.PluginMeta;
import de.mwmrs.nexura.core.plugin.PluginMigrations;
import de.mwmrs.nexura.core.plugin.PluginRegistry;
import de.mwmrs.nexura.core.plugin.PluginStates;
import de.mwmrs.nexura.core.site.SiteService;
import de.mwmrs.nexura.core.view.ContentView;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.runtime.StartupEvent;
import jakarta.annotation.Priority;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Singleton;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * Brings the plugins up at startup (SPEC §12), before anything else runs: their migrations (after
 * the core migrations, with the migration role), their rows in {@code plugin}, and the checks of
 * all extensions, which stop the application on any violation. Then the data of analyzers that
 * is missing or outdated is recomputed in the background.
 */
@Singleton
public class PluginStartup {

    private final PluginRegistry registry;
    private final PluginStates states;
    private final PluginExtensions extensions;
    private final PluginMeta meta;
    private final AgroalDataSource migration;
    private final String appRole;

    PluginStartup(PluginRegistry registry, PluginStates states, PluginExtensions extensions, PluginMeta meta,
            @DataSource("migration") AgroalDataSource migration,
            @ConfigProperty(name = "quarkus.datasource.username") String appRole) {
        this.registry = registry;
        this.states = states;
        this.extensions = extensions;
        this.meta = meta;
        this.migration = migration;
        this.appRole = appRole;
    }

    void onStart(@Observes @Priority(1) StartupEvent event) {
        PluginMigrations.migrate(registry.all(), migration, appRole);
        states.createMissing();
        Set<String> contentFields = Arrays.stream(ContentView.class.getRecordComponents())
                .map(component -> component.getName())
                .collect(Collectors.toSet());
        extensions.validate(contentFields, SiteService.PAGE_KEYS);
        meta.backfillOutdated();
    }
}

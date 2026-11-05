package de.mwmrs.nexura.core.plugin;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.jboss.logging.Logger;

/**
 * Runs the migrations of all plugins (SPEC §12), after the core migrations, with the migration
 * role. Each plugin has its own Flyway history ({@code plg_<id>_schema_history}), so plugins and
 * core number their migrations independently. Migrations run whether a plugin is enabled or
 * not: disabling a plugin keeps its data. Only the application migrates, never the importer.
 */
public final class PluginMigrations {

    private static final Logger LOG = Logger.getLogger(PluginMigrations.class);

    private static final Pattern ROLE = Pattern.compile("^[a-z_][a-z0-9_]*$");

    private PluginMigrations() {
    }

    /**
     * The default privileges give the application role DML on every new table, the history
     * included; like the core history it must stay out of the application's reach.
     */
    private static void revokeHistory(PluginDescriptor plugin, DataSource dataSource, String appRole) {
        // Both names are checked identifiers: the table name comes from the plugin ID pattern.
        String sql = "REVOKE ALL ON TABLE nexura." + plugin.historyTable() + " FROM " + appRole;
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException e) {
            throw new PluginException("Plugin " + plugin.id() + ": could not protect the migration history", e);
        }
    }

    /**
     * @param appRole the database role of the application, for {@code ${appRole}} in grants
     */
    public static void migrate(List<PluginDescriptor> plugins, DataSource dataSource, String appRole) {
        if (!ROLE.matcher(appRole).matches()) {
            throw new PluginException("Unexpected application role name " + appRole);
        }
        ClassLoader classLoader = Thread.currentThread().getContextClassLoader();
        for (PluginDescriptor plugin : plugins) {
            if (plugin.migrations().isEmpty()) {
                continue;
            }
            Flyway flyway = Flyway.configure(classLoader)
                    .dataSource(dataSource)
                    .schemas("nexura")
                    .defaultSchema("nexura")
                    .createSchemas(false)
                    .table(plugin.historyTable())
                    .locations("classpath:" + plugin.migrationRoot())
                    .resourceProvider(new PluginResourceProvider(plugin, classLoader))
                    .javaMigrationClassProvider(List::of)
                    .placeholders(Map.of("appRole", appRole))
                    // The schema holds the core tables: start the plugin's own history below its V1.
                    .baselineOnMigrate(true)
                    .baselineVersion("0")
                    .cleanDisabled(true)
                    .load();
            try {
                int applied = flyway.migrate().migrationsExecuted;
                if (applied > 0) {
                    LOG.infof("Plugin %s: applied %d migrations", plugin.id(), applied);
                }
            } catch (RuntimeException e) {
                throw new PluginException("Plugin " + plugin.id() + ": migration failed", e);
            }
            revokeHistory(plugin, dataSource, appRole);
        }
    }
}

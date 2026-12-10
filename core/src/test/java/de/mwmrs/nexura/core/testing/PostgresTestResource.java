package de.mwmrs.nexura.core.testing;

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Map;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * Starts PostgreSQL with the production role setup ({@code deploy/scripts/db-init}) and points
 * both datasources at it: the default one at the application role, {@code migration} at the
 * migration role. Tests therefore run against the real privilege separation.
 */
public class PostgresTestResource implements QuarkusTestResourceLifecycleManager {

    // Keep in sync with deploy/compose.yaml
    static final DockerImageName IMAGE = DockerImageName.parse(
                    "postgres:19-alpine@sha256:5486f5ec5895b1865a92723024e364ed90d09f3def5380251a0523df50608baa")
            .asCompatibleSubstituteFor("postgres");

    private static final String SECRETS = "/run/secrets/";

    private PostgreSQLContainer container;

    @Override
    public Map<String, String> start() {
        String migratorPassword = randomPassword();
        String appPassword = randomPassword();

        container = new PostgreSQLContainer(IMAGE)
                .withDatabaseName("nexura")
                .withEnv("NEXURA_DB_MIGRATOR_PASSWORD_FILE", SECRETS + "db_migrator_password")
                .withEnv("NEXURA_DB_APP_PASSWORD_FILE", SECRETS + "db_app_password")
                .withCopyToContainer(Transferable.of(migratorPassword), SECRETS + "db_migrator_password")
                .withCopyToContainer(Transferable.of(appPassword), SECRETS + "db_app_password")
                .withCopyFileToContainer(
                        MountableFile.forHostPath(Repository.file("deploy/scripts/db-init/01-roles.sh"), 0755),
                        "/docker-entrypoint-initdb.d/01-roles.sh");
        container.start();

        String url = container.getJdbcUrl();
        return Map.of(
                "quarkus.datasource.jdbc.url", url,
                "quarkus.datasource.username", "nexura_app",
                "quarkus.datasource.password", appPassword,
                "quarkus.datasource.migration.jdbc.url", url,
                "quarkus.datasource.migration.username", "nexura_migrator",
                "quarkus.datasource.migration.password", migratorPassword);
    }

    @Override
    public void stop() {
        if (container != null) {
            container.stop();
        }
    }

    private static String randomPassword() {
        byte[] bytes = new byte[24];
        new SecureRandom().nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }
}

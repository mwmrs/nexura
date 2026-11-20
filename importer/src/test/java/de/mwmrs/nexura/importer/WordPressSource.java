package de.mwmrs.nexura.importer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import org.testcontainers.mariadb.MariaDBContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * A MariaDB with the invented WordPress data from {@code wp/fixture.sql} and the read-only user
 * {@code nexura_import}, started once per test JVM.
 */
final class WordPressSource {

    // Keep in sync with wp-source in deploy/compose.dev.yaml
    private static final DockerImageName IMAGE = DockerImageName.parse(
                    "mariadb:11.8@sha256:e1d5495f445654134f226f55a41ce0da227116f6f27f283101f405c794d841fc")
            .asCompatibleSubstituteFor("mariadb");

    static final String READ_ONLY_USER = "nexura_import";
    static final String READ_ONLY_PASSWORD = "nur-lesen";

    private static MariaDBContainer container;

    private WordPressSource() {
    }

    static synchronized MariaDBContainer container() {
        if (container == null) {
            container = new MariaDBContainer(IMAGE)
                    .withCopyFileToContainer(MountableFile.forClasspathResource("wp/fixture.sql"),
                            "/docker-entrypoint-initdb.d/10-fixture.sql");
            container.start();
        }
        return container;
    }

    static String jdbcUrl() {
        MariaDBContainer c = container();
        return "jdbc:mariadb://" + c.getHost() + ":" + c.getMappedPort(3306) + "/" + c.getDatabaseName();
    }

    /** Changes the WordPress data as its owner (the importer itself only reads). */
    static void execute(String... statements) throws SQLException {
        MariaDBContainer c = container();
        try (Connection connection = DriverManager.getConnection(jdbcUrl(), c.getUsername(), c.getPassword());
                var statement = connection.createStatement()) {
            for (String sql : List.of(statements)) {
                statement.execute(sql);
            }
        }
    }
}

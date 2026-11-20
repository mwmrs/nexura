package de.mwmrs.nexura.importer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.main.Launch;
import io.quarkus.test.junit.main.LaunchResult;
import io.quarkus.test.junit.main.QuarkusMainLauncher;
import io.quarkus.test.junit.main.QuarkusMainTest;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@QuarkusMainTest
@WithTestResource(PostgresTestResource.class)
class ImporterMainTest {

    @Test
    @Launch("--help")
    void printsUsage(LaunchResult result) {
        assertTrue(result.getOutput().contains("--wp-jdbc-url"));
    }

    @Test
    @Launch(value = {}, exitCode = 2)
    void failsWithoutArguments(LaunchResult result) {
        assertEquals(2, result.exitCode());
    }

    @Test
    @Launch(value = {"--wp-jdbc-url=jdbc:mariadb://localhost/wp", "--wp-user=reader", "--wp-password=geheim"},
            exitCode = 2)
    void refusesAPasswordOnTheCommandLine(LaunchResult result) {
        assertTrue(result.getErrorOutput().contains("--wp-password-file"));
        assertTrue(!result.getOutput().contains("geheim") && !result.getErrorOutput().contains("geheim"));
    }

    @Test
    void runsADryRunFromTheCommandLine(QuarkusMainLauncher launcher, @TempDir Path dir) throws Exception {
        Path password = dir.resolve("wp_password");
        Files.writeString(password, WordPressSource.READ_ONLY_PASSWORD + "\n");
        Path reports = dir.resolve("reports");
        LaunchResult result = launcher.launch("--wp-jdbc-url=" + WordPressSource.jdbcUrl(),
                "--wp-user=" + WordPressSource.READ_ONLY_USER, "--wp-password-file=" + password,
                "--dry-run", "--only=users,terms", "--report-dir=" + reports);
        assertEquals(0, result.exitCode(), result.getErrorOutput());
        assertTrue(result.getOutput().contains("Probelauf"));
        try (Stream<Path> files = Files.list(reports)) {
            List<Path> written = files.toList();
            assertEquals(1, written.size());
            assertTrue(written.getFirst().getFileName().toString().matches("import-report-\\d{8}-\\d{6}\\.md"));
        }
    }
}

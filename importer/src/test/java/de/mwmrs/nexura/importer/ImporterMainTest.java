package de.mwmrs.nexura.importer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.main.Launch;
import io.quarkus.test.junit.main.LaunchResult;
import io.quarkus.test.junit.main.QuarkusMainTest;
import org.junit.jupiter.api.Test;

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
}

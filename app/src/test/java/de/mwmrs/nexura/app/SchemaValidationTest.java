package de.mwmrs.nexura.app;

import static io.restassured.RestAssured.given;

import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The entity mappings match the schema of the Flyway migrations. Production never validates
 * (strategy {@code none}), but Quarkus dev mode does and reports every mismatch at startup; this
 * test starts the application with validation, so it fails at the first mismatch.
 */
@QuarkusTest
@TestProfile(SchemaValidationTest.Validate.class)
@WithTestResource(PostgresTestResource.class)
class SchemaValidationTest {

    public static class Validate implements QuarkusTestProfile {

        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("quarkus.hibernate-orm.schema-management.strategy", "validate");
        }
    }

    @Test
    void mappingsMatchTheMigrations() {
        given().get("/").then().statusCode(200);
    }
}

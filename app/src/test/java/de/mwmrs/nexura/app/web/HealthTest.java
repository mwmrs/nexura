package de.mwmrs.nexura.app.web;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;

import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import java.net.URL;
import org.junit.jupiter.api.Test;

@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class HealthTest {

    @TestHTTPResource(value = "health", management = true)
    URL managementHealth;

    @Test
    void healthIsUpOnManagementInterface() {
        given().get(managementHealth)
                .then()
                .statusCode(200)
                .body("status", equalTo("UP"));
    }

    @Test
    void managementEndpointsAreNotOnPublicPort() {
        given().get("/q/health").then().statusCode(404);
        given().get("/q/openapi").then().statusCode(404);
    }
}

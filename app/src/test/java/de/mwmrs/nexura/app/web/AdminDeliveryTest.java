package de.mwmrs.nexura.app.web;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;

import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class AdminDeliveryTest {

    @ParameterizedTest
    @ValueSource(strings = {"/admin/", "/admin/posts/42"})
    void servesAngularShellWithoutInlineCode(String path) {
        given().get(path)
                .then()
                .statusCode(200)
                .body(containsString("<nx-root>"))
                .body(not(containsString("<style")))
                .body(not(containsString("onload=")))
                .body(not(containsString("<script>")));
    }
}

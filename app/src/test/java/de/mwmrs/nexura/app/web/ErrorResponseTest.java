package de.mwmrs.nexura.app.web;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.anyOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;

import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class ErrorResponseTest {

    /** Below a REST resource; unknown site paths get the theme's HTML 404 page (PublicSiteTest). */
    @Test
    void notFoundIsProblemDetails() {
        given().get("/test-only/does-not-exist")
                .then()
                .statusCode(404)
                .contentType(Problem.MEDIA_TYPE)
                .body("status", equalTo(404))
                .body("title", equalTo("Not Found"));
    }

    @Test
    void unexpectedErrorRevealsNothing() {
        given().get("/test-only/failure")
                .then()
                .statusCode(500)
                .contentType(Problem.MEDIA_TYPE)
                .body("title", equalTo("Internal Server Error"))
                .body(not(containsString("secret")))
                .body(not(containsString("Exception")));
    }

    /** Denied for anonymous visitors: pages redirect to the login (SPEC §6.3), the API answers 401. */
    @Test
    void endpointWithoutAccessAnnotationIsDenied() {
        given().redirects().follow(false).get("/test-only/unannotated")
                .then()
                .statusCode(anyOf(is(302), is(401), is(403)))
                .body(not(containsString("reachable")));
    }
}

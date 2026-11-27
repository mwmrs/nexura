package de.mwmrs.nexura.app.web;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;

import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ValidatableResponse;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class SecurityHeadersTest {

    // /api/v1/x: the deny policy answers anonymous requests with 401 (session cookie mechanism).
    @ParameterizedTest
    @CsvSource({"/, 200", "/admin/, 200", "/admin/some/route, 200", "/admin/missing.js, 404", "/does-not-exist, 404",
            "/api/v1/x, 401", "/theme-assets/default/0.0.0/js/site.js, 404"})
    void everyResponseCarriesSecurityHeaders(String path, int status) {
        ValidatableResponse response = given().redirects().follow(false)
                .get(path)
                .then()
                .statusCode(status);
        assertSecurityHeaders(response);
    }

    @ParameterizedTest
    @CsvSource({"/media/1/missing.webp", "/media/x"})
    void mediaMayBeEmbeddedByOtherSites(String path) {
        given().redirects().follow(false).get(path)
                .then()
                .header("Cross-Origin-Resource-Policy", equalTo("cross-origin"))
                .header("X-Content-Type-Options", equalTo("nosniff"));
    }

    static void assertSecurityHeaders(ValidatableResponse response) {
        response.header("Content-Security-Policy", equalTo(SecurityHeadersFilter.CONTENT_SECURITY_POLICY))
                .header("Content-Security-Policy", not(containsString("unsafe-")))
                .header("X-Content-Type-Options", equalTo("nosniff"))
                .header("Referrer-Policy", equalTo("strict-origin-when-cross-origin"))
                .header("Permissions-Policy", containsString("camera=()"))
                .header("Cross-Origin-Opener-Policy", equalTo("same-origin"))
                .header("Cross-Origin-Resource-Policy", equalTo("same-origin"))
                .header("X-Frame-Options", equalTo("DENY"))
                .header("Strict-Transport-Security", equalTo("max-age=31536000; includeSubDomains"))
                .header("Server", nullValue());
    }
}

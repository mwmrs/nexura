package de.mwmrs.nexura.app.api;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.app.testing.Accounts;
import de.mwmrs.nexura.app.testing.Browser;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.auth.Tokens;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** API tokens (SPEC §13.6): issued by admins, used by machine clients with {@code Authorization: Bearer}. */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class ApiTokenTest {

    private static final String P = "apitok-";
    private static final String USERS = "/api/v1/users";

    @Inject
    Accounts accounts;

    @Inject
    EntityManager entityManager;

    private static long adminId;
    private static Browser admin;

    @BeforeEach
    void signIn() {
        if (admin == null) {
            adminId = accounts.create(P + "admin", Role.ADMIN, true);
            admin = accounts.signedIn(P + "admin", adminId);
        }
    }

    @Test
    void aTokenActsAsItsUserWithoutSessionOrCsrfToken() {
        long id = accounts.create(P + "bot", Role.CONTRIBUTOR, true);
        ExtractableResponse<Response> created = admin.api("POST", tokens(id),
                Map.of("name", "n8n FamZ-Redakteur", "days", 30), null);
        assertEquals(201, created.statusCode());
        String token = created.jsonPath().getString("token");
        assertTrue(token.startsWith("nx_"), token);
        assertEquals("n8n FamZ-Redakteur", created.jsonPath().getString("summary.name"));
        assertNull(created.jsonPath().getString("summary.lastUsedAt"));
        assertEquals(1, accounts.events(id, "api_token_created"));
        assertEquals(1L, stored(Tokens.hash(token)));
        assertEquals(0L, stored(token));

        assertEquals(200, bearer(token).get("/api/v1/terms?taxonomy=tag").then().extract().statusCode());
        assertEquals(200, bearer(token).get("/api/v1/media?kind=image&q=x").then().extract().statusCode());
        ExtractableResponse<Response> draft = bearer(token).contentType(ContentType.JSON)
                .body(Map.of("type", "post", "title", "Von n8n", "status", "draft"))
                .post("/api/v1/contents").then().extract();
        assertEquals(201, draft.statusCode());
        assertEquals(id, draft.jsonPath().getLong("authorId"));
        assertEquals("draft", draft.jsonPath().getString("status"));
        // The draft is a contributor's own: no session cookie comes back.
        assertNull(draft.cookie(Browser.SESSION));

        ExtractableResponse<Response> listed = admin.get(tokens(id));
        assertEquals(200, listed.statusCode());
        assertTrue(listed.jsonPath().getBoolean("allowed"));
        assertEquals(List.of("n8n FamZ-Redakteur"), listed.jsonPath().getList("items.name"));
        assertNotNull(listed.jsonPath().getString("items[0].lastUsedAt"));
        assertFalse(listed.asString().contains(token));
    }

    @Test
    void unusableTokensAreRefused() {
        assertEquals(401, bearer("nx_" + "a".repeat(43)).get("/api/v1/terms").then().extract().statusCode());
        assertEquals(401, bearer("kein-token").get("/api/v1/terms").then().extract().statusCode());
        assertEquals(401, given().get("/api/v1/terms").then().extract().statusCode());

        long id = accounts.create(P + "limited", Role.AUTHOR, true);
        String token = issue(id);
        // A token is no admin and has no session for re-authentication or logout.
        assertEquals(403, bearer(token).get(USERS).then().extract().statusCode());
        assertEquals(403, bearer(token).get("/api/v1/redirects").then().extract().statusCode());
        assertEquals(401, bearer(token).post("/api/v1/auth/logout").then().extract().statusCode());
        // Only /api/v1 accepts tokens; elsewhere the header is ignored.
        assertEquals(302, bearer(token).redirects().follow(false).get("/account").then().extract().statusCode());
        // A browser on another site would still be stopped by the origin check.
        assertEquals(403, bearer(token).header("Sec-Fetch-Site", "cross-site").contentType(ContentType.JSON)
                .body(Map.of("type", "post", "title", "x")).post("/api/v1/contents").then().extract().statusCode());

        QuarkusTransaction.requiringNew().run(() -> entityManager.createNativeQuery(
                        "UPDATE api_token SET expires_at = now() - interval '1 minute' WHERE token_hash = ?1")
                .setParameter(1, Tokens.hash(token))
                .executeUpdate());
        assertEquals(401, bearer(token).get("/api/v1/terms").then().extract().statusCode());
        assertEquals(List.of(), admin.get(tokens(id)).jsonPath().getList("items"));
    }

    @Test
    void onlyActiveAuthorsAndContributorsGetTokens() {
        long editor = accounts.create(P + "editor", Role.EDITOR, true);
        long member = accounts.create(P + "member", Role.MEMBER, true);
        ExtractableResponse<Response> refused = admin.api("POST", tokens(editor), Map.of("name", "x", "days", 30),
                null);
        assertEquals(422, refused.statusCode());
        assertEquals("id", refused.jsonPath().getString("errors[0].field"));
        assertFalse(admin.get(tokens(editor)).jsonPath().getBoolean("allowed"));
        assertEquals(422, admin.api("POST", tokens(member), Map.of("name", "x", "days", 30), null).statusCode());
        assertEquals(422, admin.api("POST", tokens(adminId), Map.of("name", "x", "days", 30), null).statusCode());

        long author = accounts.create(P + "author", Role.AUTHOR, true);
        Map<String, Object> invalid = new HashMap<>();
        invalid.put("name", " ");
        invalid.put("days", 366);
        ExtractableResponse<Response> bad = admin.api("POST", tokens(author), invalid, null);
        assertEquals(422, bad.statusCode());
        assertEquals(List.of("name", "days"), bad.jsonPath().getList("errors.field"));
        assertEquals(422, admin.api("POST", tokens(author), Map.of("name", "x"), null).statusCode());
        assertEquals(404, admin.api("POST", tokens(Long.MAX_VALUE), Map.of("name", "x", "days", 1), null)
                .statusCode());

        long otherAdmin = accounts.create(P + "editor-browser", Role.EDITOR, true);
        Browser editorBrowser = accounts.signedIn(P + "editor-browser", otherAdmin);
        assertEquals(403, editorBrowser.api("POST", tokens(author), Map.of("name", "x", "days", 30), null)
                .statusCode());
        assertEquals(403, editorBrowser.get(tokens(author)).statusCode());
    }

    @Test
    void revokingWorksSinglyAndThroughAccountChanges() {
        long id = accounts.create(P + "revoked", Role.AUTHOR, true);
        String first = issue(id);
        String second = issue(id);
        long firstId = admin.get(tokens(id)).jsonPath().getLong("items[1].id");

        assertEquals(204, admin.api("DELETE", tokens(id) + "/" + firstId, null, null).statusCode());
        assertEquals(404, admin.api("DELETE", tokens(id) + "/" + firstId, null, null).statusCode());
        assertEquals(1, accounts.events(id, "api_token_revoked"));
        assertEquals(401, bearer(first).get("/api/v1/terms").then().extract().statusCode());
        assertEquals(200, bearer(second).get("/api/v1/terms").then().extract().statusCode());

        // Ending the sessions ends the tokens too.
        assertEquals(200, admin.api("DELETE", USERS + "/" + id + "/sessions", null, null).statusCode());
        assertEquals(401, bearer(second).get("/api/v1/terms").then().extract().statusCode());
        assertEquals(1, accounts.events(id, "api_tokens_revoked"));

        // A role change revokes them (an editor must not keep a token).
        String third = issue(id);
        ExtractableResponse<Response> user = admin.get(USERS + "/" + id);
        assertEquals(200, admin.api("PUT", USERS + "/" + id, input(user, "contributor", true),
                user.header("ETag")).statusCode());
        assertEquals(401, bearer(third).get("/api/v1/terms").then().extract().statusCode());

        // Deactivating revokes them.
        String fourth = issue(id);
        user = admin.get(USERS + "/" + id);
        assertEquals(200, admin.api("PUT", USERS + "/" + id, input(user, "contributor", false),
                user.header("ETag")).statusCode());
        assertEquals(401, bearer(fourth).get("/api/v1/terms").then().extract().statusCode());
        assertEquals(List.of(), admin.get(tokens(id)).jsonPath().getList("items"));
        assertEquals(3, accounts.events(id, "api_tokens_revoked"));
    }

    @Test
    void issuingNeedsAFreshReauthentication() {
        long id = accounts.create(P + "stale-admin", Role.ADMIN, true);
        Browser stale = accounts.signedIn(P + "stale-admin", id);
        accounts.age(Tokens.hash(stale.cookie(Browser.SESSION)), Duration.ofMinutes(11), Duration.ZERO);
        long author = accounts.create(P + "stale-target", Role.AUTHOR, true);

        assertEquals(200, stale.get(tokens(author)).statusCode());
        ExtractableResponse<Response> refused = stale.api("POST", tokens(author), Map.of("name", "x", "days", 30),
                null);
        assertEquals(403, refused.statusCode());
        assertEquals("urn:nexura:problem:reauth-required", refused.jsonPath().getString("type"));
        assertEquals(List.of(), admin.get(tokens(author)).jsonPath().getList("items"));
    }

    private String issue(long userId) {
        ExtractableResponse<Response> created = admin.api("POST", tokens(userId), Map.of("name", "test", "days", 1),
                null);
        assertEquals(201, created.statusCode(), created.asString());
        return created.jsonPath().getString("token");
    }

    private static String tokens(long userId) {
        return USERS + "/" + userId + "/api-tokens";
    }

    private static RequestSpecification bearer(String token) {
        return given().header("Authorization", "Bearer " + token);
    }

    private long stored(String hash) {
        return QuarkusTransaction.requiringNew().call(() -> ((Number) entityManager.createNativeQuery(
                        "SELECT count(*) FROM api_token WHERE token_hash = ?1")
                .setParameter(1, hash)
                .getSingleResult()).longValue());
    }

    private static Map<String, Object> input(ExtractableResponse<Response> user, String role, boolean active) {
        Map<String, Object> input = new HashMap<>();
        input.put("username", user.jsonPath().getString("user.username"));
        input.put("email", user.jsonPath().getString("user.email"));
        input.put("displayName", user.jsonPath().getString("user.displayName"));
        input.put("slug", user.jsonPath().getString("user.slug"));
        input.put("role", role);
        input.put("active", active);
        return input;
    }
}

package de.mwmrs.nexura.app.api;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import de.mwmrs.nexura.app.auth.SessionCookies;
import de.mwmrs.nexura.app.testing.Accounts;
import de.mwmrs.nexura.app.testing.Browser;
import de.mwmrs.nexura.app.testing.Fixtures;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The own author photo (SPEC §5.1, §15) and the photo in the user management. */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class ProfileApiTest {

    private static final String P = "profile-";
    private static final String PHOTO = "/api/v1/profile/photo";

    @Inject
    Accounts accounts;

    @Inject
    Fixtures fixtures;

    @Test
    void staffSetAndRemoveTheirOwnPublicPhoto() {
        long id = accounts.create(P + "author", Role.AUTHOR, true);
        Browser author = accounts.signedIn(P + "author", id);
        UUID photo = fixtures.medium("public", "image/jpeg", null);

        ExtractableResponse<Response> set = author.api("PUT", PHOTO, photo(photo), null);
        assertEquals(200, set.statusCode());
        assertEquals(photo.toString(), set.jsonPath().getString("mediaId"));
        assertEquals(photo.toString(), author.get("/api/v1/auth/me").jsonPath().getString("photoMediaId"));
        assertEquals(photo.toString(), author.get(PHOTO).jsonPath().getString("mediaId"));
        // Saving changes the version that the user management works with.
        assertEquals(1, accounts.user(id).version);

        ExtractableResponse<Response> removed = author.api("PUT", PHOTO, photo(null), null);
        assertEquals(200, removed.statusCode());
        assertNull(removed.jsonPath().getString("mediaId"));
        assertNull(author.get("/api/v1/auth/me").jsonPath().getString("photoMediaId"));
    }

    @Test
    void onlyPublicImagesFromTheVisibleLibraryAreAccepted() {
        long id = accounts.create(P + "picky", Role.AUTHOR, true);
        Browser author = accounts.signedIn(P + "picky", id);

        assertRefused(author, fixtures.medium("protected", "image/jpeg", id), "must be public");
        assertRefused(author, fixtures.medium("public", "application/pdf", null), "must be an image");
        // Someone else's protected image is invisible to authors and looks unknown.
        assertRefused(author, fixtures.medium("protected", "image/jpeg", null), "refers to an unknown medium");
        assertRefused(author, UUID.randomUUID(), "refers to an unknown medium");
        assertNull(accounts.user(id).photoMediaId);
    }

    @Test
    void membersHaveNoProfileAndChangesNeedTheCsrfToken() {
        long memberId = accounts.create(P + "member", Role.MEMBER, true);
        Browser member = accounts.signedIn(P + "member", memberId);
        UUID photo = fixtures.medium("public", "image/jpeg", null);
        assertEquals(403, member.api("PUT", PHOTO, photo(photo), null).statusCode());

        long id = accounts.create(P + "nocsrf", Role.EDITOR, true);
        Browser editor = accounts.signedIn(P + "nocsrf", id);
        int status = given().redirects().follow(false)
                .cookie(SessionCookies.SESSION, editor.cookie(SessionCookies.SESSION))
                .contentType("application/json").body(photo(photo))
                .put(PHOTO).statusCode();
        assertEquals(403, status);
        assertNull(accounts.user(id).photoMediaId);
    }

    @Test
    void adminsSetPhotosAndAnOldFormDoesNotWriteBackTheOldOne() {
        long adminId = accounts.create(P + "admin", Role.ADMIN, true);
        Browser admin = accounts.signedIn(P + "admin", adminId);
        long id = accounts.create(P + "target", Role.CONTRIBUTOR, true);
        String path = "/api/v1/users/" + id;
        UUID first = fixtures.medium("public", "image/jpeg", null);

        ExtractableResponse<Response> updated = admin.api("PUT", path, input(id, first), "\"0\"");
        assertEquals(200, updated.statusCode());
        assertEquals(first.toString(), updated.jsonPath().getString("photoMediaId"));
        assertEquals("\"1\"", updated.header("ETag"));

        // The user picks another photo; the admin's form with version 1 is now stale.
        UUID second = fixtures.medium("public", "image/jpeg", null);
        Browser target = accounts.signedIn(P + "target", id);
        assertEquals(200, target.api("PUT", PHOTO, photo(second), null).statusCode());
        assertEquals(409, admin.api("PUT", path, input(id, first), "\"1\"").statusCode());
        assertEquals(second.toString(), admin.get(path).jsonPath().getString("photoMediaId"));

        ExtractableResponse<Response> refused = admin.api("PUT", path,
                input(id, fixtures.medium("protected", "image/jpeg", null)), "\"2\"");
        assertEquals(422, refused.statusCode());
        assertEquals("photoMediaId", refused.jsonPath().getString("errors[0].field"));
    }

    /** A photo counts as use of the medium: the library names it and refuses to delete it. */
    @Test
    void photosInUseCannotBeDeleted() {
        long adminId = accounts.create(P + "librarian", Role.ADMIN, true);
        Browser admin = accounts.signedIn(P + "librarian", adminId);
        long id = accounts.create(P + "pictured", Role.EDITOR, true);
        UUID photo = fixtures.medium("public", "image/jpeg", null);
        fixtures.photo(id, photo);

        ExtractableResponse<Response> usage = admin.get("/api/v1/media/" + photo + "/usage");
        assertEquals(200, usage.statusCode());
        assertEquals(1, usage.jsonPath().getInt("photoUsers"));
        ExtractableResponse<Response> refused = admin.api("DELETE", "/api/v1/media/" + photo, null, "\"0\"");
        assertEquals(409, refused.statusCode());
        assertEquals("urn:nexura:problem:media-in-use", refused.jsonPath().getString("type"));

        fixtures.photo(id, null);
        assertEquals(204, admin.api("DELETE", "/api/v1/media/" + photo, null, "\"0\"").statusCode());
    }

    private static void assertRefused(Browser browser, UUID mediaId, String message) {
        ExtractableResponse<Response> refused = browser.api("PUT", PHOTO, photo(mediaId), null);
        assertEquals(422, refused.statusCode(), message);
        assertEquals("photoMediaId", refused.jsonPath().getString("errors[0].field"));
        assertEquals(message, refused.jsonPath().getString("errors[0].message"));
    }

    private static Map<String, Object> photo(UUID mediaId) {
        Map<String, Object> body = new HashMap<>();
        body.put("mediaId", mediaId == null ? null : mediaId.toString());
        return body;
    }

    private Map<String, Object> input(long id, UUID photo) {
        var user = accounts.user(id);
        Map<String, Object> input = new HashMap<>();
        input.put("username", user.username);
        input.put("email", user.email);
        input.put("displayName", user.displayName);
        input.put("slug", user.slug);
        input.put("role", user.role.code());
        input.put("active", user.active);
        input.put("photoMediaId", photo.toString());
        return input;
    }
}

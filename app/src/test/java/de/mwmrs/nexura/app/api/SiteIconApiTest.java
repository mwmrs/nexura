package de.mwmrs.nexura.app.api;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.app.testing.Accounts;
import de.mwmrs.nexura.app.testing.Browser;
import de.mwmrs.nexura.app.testing.Fixtures;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.testing.GarageTestResource;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import de.mwmrs.nexura.core.testing.VipsTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The site icon: {@code /api/v1/site-icon} and its delivery to browsers and iOS (SPEC §8.1, §14, §15). */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
@WithTestResource(GarageTestResource.class)
@WithTestResource(VipsTestResource.class)
class SiteIconApiTest {

    private static final String P = "icon-";
    private static final String ICON = "/api/v1/site-icon";
    private static final String MEDIA = "/api/v1/media";
    private static final List<String> ADDRESSES = List.of("/favicon.ico", "/apple-touch-icon.png",
            "/apple-touch-icon-precomposed.png");

    @Inject
    Accounts accounts;

    @Inject
    Fixtures fixtures;

    @AfterEach
    void removeIcon() {
        fixtures.sql("DELETE FROM setting WHERE key = 'site.icon'");
    }

    @Test
    void theIconIsDeliveredToEveryoneUnderTheWellKnownAddresses() {
        long id = accounts.create(P + "admin", Role.ADMIN, true);
        Browser admin = accounts.signedIn(P + "admin", id);
        for (String address : ADDRESSES) {
            assertEquals(404, guest(address).statusCode(), address);
        }
        assertNull(admin.get(ICON).jsonPath().getString("mediaId"));

        // Not quite square, like the icon that FamZ had in WordPress.
        UUID first = upload(admin, 264, 266, "public");
        ExtractableResponse<Response> set = admin.api("PUT", ICON, icon(first), null);
        assertEquals(200, set.statusCode(), set.asString());
        assertEquals(first.toString(), set.jsonPath().getString("mediaId"));
        assertEquals(first.toString(), admin.get(ICON).jsonPath().getString("mediaId"));
        byte[] original = guest("/media/" + first + "/original.png").asByteArray();
        for (String address : ADDRESSES) {
            ExtractableResponse<Response> response = guest(address);
            assertEquals(200, response.statusCode(), address);
            assertEquals("image/png", response.contentType(), address);
            assertArrayEquals(original, response.asByteArray(), address);
        }

        // The address stays when the icon changes: cached shortly and checked again.
        ExtractableResponse<Response> served = guest("/favicon.ico");
        assertTrue(served.header("Cache-Control").startsWith("public, max-age="));
        assertFalse(served.header("Cache-Control").contains("immutable"));
        String tag = served.header("ETag");
        assertEquals(304, given().header("If-None-Match", tag).get("/favicon.ico").statusCode());
        UUID second = upload(admin, 180, 180, "public");
        assertEquals(200, admin.api("PUT", ICON, icon(second), null).statusCode());
        assertEquals(200, given().header("If-None-Match", tag).get("/favicon.ico").statusCode());
        // The same icon again changes nothing.
        assertEquals(200, admin.api("PUT", ICON, icon(second), null).statusCode());
        assertEquals(2, accounts.events(id, "site_icon_changed"));

        assertEquals(200, admin.api("PUT", ICON, icon(null), null).statusCode());
        assertNull(admin.get(ICON).jsonPath().getString("mediaId"));
        assertEquals(404, guest("/favicon.ico").statusCode());
        assertEquals(3, accounts.events(id, "site_icon_changed"));
    }

    @Test
    void onlyPublicSquarePngOrJpegImagesOfAUsefulSizeAreAccepted() {
        Browser admin = accounts.signedIn(P + "picky", accounts.create(P + "picky", Role.ADMIN, true));
        assertRefused(admin, UUID.randomUUID(), "refers to an unknown medium");
        assertRefused(admin, fixtures.medium("public", "application/pdf", null), "must be a PNG or JPEG image");
        assertRefused(admin, fixtures.medium("public", "image/webp", null), "must be a PNG or JPEG image");
        assertRefused(admin, upload(admin, 200, 200, "protected"), "must be public");
        assertRefused(admin, upload(admin, 300, 200, "public"), "must be square");
        String size = "must be between 180 and 1024 pixels wide and high";
        assertRefused(admin, upload(admin, 179, 180, "public"), size);
        assertRefused(admin, upload(admin, 1024, 1025, "public"), size);
        assertEquals(404, guest("/favicon.ico").statusCode());
    }

    @Test
    void theImageInUseCannotBeDeletedAndDisappearsWhenProtected() {
        Browser admin = accounts.signedIn(P + "keeper", accounts.create(P + "keeper", Role.ADMIN, true));
        UUID id = upload(admin, 200, 200, "public");
        String path = MEDIA + "/" + id;
        assertFalse(admin.get(path + "/usage").jsonPath().getBoolean("siteIcon"));
        assertEquals(200, admin.api("PUT", ICON, icon(id), null).statusCode());
        assertTrue(admin.get(path + "/usage").jsonPath().getBoolean("siteIcon"));

        ExtractableResponse<Response> refused = admin.api("DELETE", path, null, "\"0\"");
        assertEquals(409, refused.statusCode());
        assertEquals("urn:nexura:problem:media-in-use", refused.jsonPath().getString("type"));

        assertEquals(200, admin.api("PUT", path, Map.of("visibility", "protected"), "\"0\"").statusCode());
        assertEquals(404, guest("/favicon.ico").statusCode());
        // Not even for those who may see the image itself.
        assertEquals(404, admin.get("/favicon.ico").statusCode());

        assertEquals(200, admin.api("PUT", ICON, icon(null), null).statusCode());
        assertEquals(204, admin.api("DELETE", path, null, "\"1\"").statusCode());
    }

    @Test
    void onlyAdminsReadAndChangeTheSetting() {
        Browser editor = accounts.signedIn(P + "editor", accounts.create(P + "editor", Role.EDITOR, true));
        UUID id = upload(editor, 200, 200, "public");
        assertEquals(403, editor.get(ICON).statusCode());
        assertEquals(403, editor.api("PUT", ICON, icon(id), null).statusCode());
        assertEquals(401, guest(ICON).statusCode());
        assertEquals(404, guest("/favicon.ico").statusCode());
    }

    private static ExtractableResponse<Response> guest(String path) {
        return given().redirects().follow(false).get(path).then().extract();
    }

    private static UUID upload(Browser browser, int width, int height, String visibility) {
        ExtractableResponse<Response> created = browser.upload(MEDIA, "logo.png",
                de.mwmrs.nexura.core.media.Fixtures.uniquePng(width, height), "visibility", visibility);
        assertEquals(201, created.statusCode(), created.asString());
        return UUID.fromString(created.jsonPath().getString("id"));
    }

    private static void assertRefused(Browser admin, UUID mediaId, String message) {
        ExtractableResponse<Response> refused = admin.api("PUT", ICON, icon(mediaId), null);
        assertEquals(422, refused.statusCode(), message);
        assertEquals("mediaId", refused.jsonPath().getString("errors[0].field"));
        assertEquals(message, refused.jsonPath().getString("errors[0].message"));
    }

    private static Map<String, Object> icon(UUID mediaId) {
        Map<String, Object> body = new HashMap<>();
        body.put("mediaId", mediaId == null ? null : mediaId.toString());
        return body;
    }
}

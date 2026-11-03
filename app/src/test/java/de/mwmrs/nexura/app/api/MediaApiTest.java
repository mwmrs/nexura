package de.mwmrs.nexura.app.api;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.app.testing.Accounts;
import de.mwmrs.nexura.app.testing.Browser;
import de.mwmrs.nexura.app.testing.Fixtures;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.content.Visibility;
import de.mwmrs.nexura.core.testing.GarageTestResource;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import de.mwmrs.nexura.core.testing.VipsTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.s3.S3Client;

/** {@code /api/v1/media}: upload checks, re-encoding, rights and the private bucket (SPEC §6.1, §11, §14). */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
@WithTestResource(GarageTestResource.class)
@WithTestResource(VipsTestResource.class)
class MediaApiTest {

    private static final String P = "mapi-";
    private static final String MEDIA = "/api/v1/media";

    @Inject
    Accounts accounts;

    @Inject
    Fixtures fixtures;

    @Inject
    S3Client s3;

    private static Map<String, Long> ids;
    private static Map<String, Browser> browsers;

    @BeforeEach
    void signIn() {
        if (browsers != null) {
            return;
        }
        Map<String, Long> users = new HashMap<>();
        Map<String, Browser> signedIn = new HashMap<>();
        for (var entry : Map.of("admin", Role.ADMIN, "editor", Role.EDITOR, "author", Role.AUTHOR,
                "author2", Role.AUTHOR, "contributor", Role.CONTRIBUTOR, "throttled", Role.AUTHOR,
                "member", Role.MEMBER).entrySet()) {
            long id = accounts.create(P + entry.getKey(), entry.getValue(), true);
            users.put(entry.getKey(), id);
            signedIn.put(entry.getKey(), accounts.signedIn(P + entry.getKey(), id));
        }
        ids = users;
        browsers = signedIn;
    }

    @Test
    void uploadReencodesTheImageIntoThePrivateBucket() throws IOException {
        byte[] original = de.mwmrs.nexura.core.media.Fixtures.read("rotated-p3.jpg");
        ExtractableResponse<Response> created = as("author").upload(MEDIA, "..\\Ordner/Urlaub\u0007.jpg", original,
                "alt", "  Ein Strand  ", "caption", "Sommer");
        assertEquals(201, created.statusCode(), created.asString());
        UUID id = UUID.fromString(created.jsonPath().getString("id"));
        assertTrue(created.header("Location").endsWith(MEDIA + "/" + id));
        assertEquals("\"0\"", created.header("ETag"));
        assertEquals("image/jpeg", created.jsonPath().getString("mimeType"));
        assertEquals("Urlaub.jpg", created.jsonPath().getString("filename"));
        assertEquals(40, created.jsonPath().getInt("width"));
        assertEquals(60, created.jsonPath().getInt("height"));
        assertEquals("Ein Strand", created.jsonPath().getString("alt"));
        assertEquals("public", created.jsonPath().getString("visibility"));
        assertEquals(ids.get("author"), created.jsonPath().getLong("uploadedBy"));
        assertTrue(created.jsonPath().getBoolean("permissions.write"));
        assertFalse(created.jsonPath().getBoolean("permissions.delete"));

        String key = fixtures.storageKey(id);
        assertEquals("media/" + id + "/original.jpg", key);
        byte[] stored = s3.getObjectAsBytes(r -> r.bucket(GarageTestResource.BUCKET).key(key)).asByteArray();
        assertEquals(created.jsonPath().getLong("sizeBytes"), stored.length);
        String text = new String(stored, StandardCharsets.ISO_8859_1);
        assertFalse(text.contains("secret-artist"));
        assertFalse(text.contains("Exif"));
    }

    @Test
    void pdfsAreStoredUnchanged() {
        byte[] pdf = de.mwmrs.nexura.core.media.Fixtures.pdf();
        ExtractableResponse<Response> created = as("editor").upload(MEDIA, "Satzung.pdf", pdf);
        assertEquals(201, created.statusCode());
        assertEquals("application/pdf", created.jsonPath().getString("mimeType"));
        assertNull(created.jsonPath().get("width"));
        UUID id = UUID.fromString(created.jsonPath().getString("id"));
        assertArrayEquals(pdf, s3.getObjectAsBytes(r -> r.bucket(GarageTestResource.BUCKET)
                .key(fixtures.storageKey(id))).asByteArray());
        assertEquals("media/" + id + "/original.pdf", fixtures.storageKey(id));
    }

    @Test
    void manipulatedFilesAreRejectedAndRecorded() throws IOException {
        long before = accounts.events(ids.get("author2"), "media_rejected");
        byte[] jpeg = de.mwmrs.nexura.core.media.Fixtures.read("rotated-p3.jpg");
        Map<String, byte[]> files = Map.of(
                "bild.png", "<svg xmlns=\"http://www.w3.org/2000/svg\" onload=\"alert(1)\"/>"
                        .getBytes(StandardCharsets.UTF_8),
                "bild.jpg", "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8),
                "kaputt.jpg", de.mwmrs.nexura.core.media.Fixtures.truncated(jpeg, jpeg.length / 2),
                "bombe.png", de.mwmrs.nexura.core.media.Fixtures.pngBomb(100_000, 100_000));
        for (var file : files.entrySet()) {
            ExtractableResponse<Response> rejected = as("author2").upload(MEDIA, file.getKey(), file.getValue());
            assertEquals(422, rejected.statusCode(), file.getKey());
            assertEquals("file", rejected.jsonPath().getString("errors[0].field"));
        }
        assertEquals("must be a JPEG, PNG, GIF, WebP or PDF file", as("author2")
                .upload(MEDIA, "x.svg", "<svg/>".getBytes(StandardCharsets.UTF_8))
                .jsonPath().getString("errors[0].message"));
        assertEquals(before + files.size() + 1, accounts.events(ids.get("author2"), "media_rejected"));
        // Nothing of it is in the library.
        assertEquals(0, as("admin").get(MEDIA + "?q=bombe").jsonPath().getList("items").size());
    }

    @Test
    void sizeLimits() {
        // Above the body limit the server answers before the API.
        assertEquals(413, as("author").upload(MEDIA, "gross.jpg", new byte[12 * 1024 * 1024]).statusCode());
        ExtractableResponse<Response> tooLarge = as("author").upload(MEDIA, "gross.jpg",
                new byte[10 * 1024 * 1024 + 1]);
        assertEquals(422, tooLarge.statusCode());
        assertEquals("must not be larger than 10 MB", tooLarge.jsonPath().getString("errors[0].message"));
        assertEquals(422, as("author").upload(MEDIA, "leer.jpg", new byte[0]).statusCode());
    }

    @Test
    void rolesAndCsrf() throws IOException {
        byte[] png = de.mwmrs.nexura.core.media.Fixtures.read("alpha.png");
        assertEquals(403, as("contributor").upload(MEDIA, "a.png", png).statusCode());
        assertEquals(403, as("member").upload(MEDIA, "a.png", png).statusCode());
        assertEquals(403, as("member").get(MEDIA).statusCode());
        assertEquals(403, as("author").upload(false, MEDIA, "a.png", png).statusCode());
        assertEquals(200, as("contributor").get(MEDIA).statusCode());

        UUID id = upload("author", "gif-" + P, "animated.gif", "public");
        String path = MEDIA + "/" + id;
        Map<String, Object> change = Map.of("alt", "Animation", "visibility", "public");
        assertEquals(200, as("contributor").get(path).statusCode());
        assertFalse(as("contributor").get(path).jsonPath().getBoolean("permissions.write"));
        assertEquals(403, as("contributor").api("PUT", path, change, "\"0\"").statusCode());
        assertEquals(403, as("author2").api("PUT", path, change, "\"0\"").statusCode());
        assertEquals(403, as("author").api("DELETE", path, null, "\"0\"").statusCode());

        ExtractableResponse<Response> updated = as("author").api("PUT", path, change, "\"0\"");
        assertEquals(200, updated.statusCode());
        assertEquals("\"1\"", updated.header("ETag"));
        assertEquals("Animation", updated.jsonPath().getString("alt"));
        assertNull(updated.jsonPath().getString("caption"));
        assertEquals(200, as("editor").api("PUT", path, Map.of("caption", "Bunt", "visibility", "protected"),
                "\"1\"").statusCode());
    }

    @Test
    void protectedMediaOfOthersAreInvisibleToAuthors() throws IOException {
        UUID hidden = upload("author", P + "geheim", "plain.webp", "protected");
        String path = MEDIA + "/" + hidden;
        assertEquals(200, as("author").get(path).statusCode());
        assertEquals(200, as("editor").get(path).statusCode());
        assertEquals(404, as("author2").get(path).statusCode());
        assertEquals(404, as("contributor").get(path).statusCode());
        assertEquals(404, as("author2").api("PUT", path, Map.of("visibility", "public"), "\"0\"").statusCode());

        assertFalse(listed("author2", hidden));
        assertFalse(listed("contributor", hidden));
        assertTrue(listed("author", hidden));
        assertTrue(listed("admin", hidden));
        assertEquals(404, as("admin").get(MEDIA + "/" + UUID.randomUUID()).statusCode());
        assertEquals(404, as("admin").get(MEDIA + "/kein-uuid").statusCode());
    }

    @Test
    void duplicatesReturnTheVisibleMedium() throws IOException {
        byte[] gif = de.mwmrs.nexura.core.media.Fixtures.polyglot(
                de.mwmrs.nexura.core.media.Fixtures.read("animated.gif"));
        ExtractableResponse<Response> first = as("author").upload(MEDIA, "eins.gif", gif, "visibility", "protected");
        assertEquals(201, first.statusCode());
        String id = first.jsonPath().getString("id");

        // The other author may not see the protected one: a medium of their own.
        ExtractableResponse<Response> other = as("author2").upload(MEDIA, "zwei.gif", gif);
        assertEquals(201, other.statusCode());
        assertNotEquals(id, other.jsonPath().getString("id"));
        // The editor sees both and gets the older one back, nothing new is stored.
        ExtractableResponse<Response> again = as("editor").upload(MEDIA, "drei.gif", gif);
        assertEquals(200, again.statusCode());
        assertEquals(id, again.jsonPath().getString("id"));
        assertEquals("eins.gif", again.jsonPath().getString("filename"));
        assertEquals(200, as("author").upload(MEDIA, "vier.gif", gif).statusCode());
    }

    @Test
    void deleteIsSoftAndRefusedWhileInUse() throws IOException {
        UUID used = upload("editor", P + "verwendet", "alpha.png", "public");
        UUID featured = upload("editor", P + "titelbild", "cmyk.jpg", "public");
        long post = fixtures.content(ContentType.POST, P + "mit-bild", Visibility.PUBLIC, ids.get("editor"), null,
                false, null);
        fixtures.contentMedia(post, used);
        fixtures.featuredMedia(post, featured);
        for (UUID id : List.of(used, featured)) {
            ExtractableResponse<Response> refused = as("editor").api("DELETE", MEDIA + "/" + id, null, "\"0\"");
            assertEquals(409, refused.statusCode());
            assertEquals("urn:nexura:problem:media-in-use", refused.jsonPath().getString("type"));
        }

        byte[] file = unique(de.mwmrs.nexura.core.media.Fixtures.read("rotated-p3.jpg"));
        ExtractableResponse<Response> created = as("author").upload(MEDIA, "weg.jpg", file);
        assertEquals(201, created.statusCode());
        UUID unused = UUID.fromString(created.jsonPath().getString("id"));
        String path = MEDIA + "/" + unused;
        assertEquals(428, as("editor").api("DELETE", path, null, null).statusCode());
        assertEquals(409, as("editor").api("DELETE", path, null, "\"7\"").statusCode());
        assertEquals(204, as("editor").api("DELETE", path, null, "\"0\"").statusCode());
        assertEquals(404, as("editor").get(path).statusCode());
        assertFalse(listed("admin", unused));
        assertEquals(1, accounts.events(ids.get("editor"), "media_deleted"));
        // The file stays in the bucket (soft delete); the same file again is a new medium.
        s3.headObject(r -> r.bucket(GarageTestResource.BUCKET).key(fixtures.storageKey(unused)));
        ExtractableResponse<Response> again = as("author").upload(MEDIA, "weg.jpg", file);
        assertEquals(201, again.statusCode());
        assertNotEquals(unused.toString(), again.jsonPath().getString("id"));
    }

    @Test
    void uploadsAreRateLimitedPerUser() {
        byte[] junk = "kein bild".getBytes(StandardCharsets.UTF_8);
        for (int i = 0; i < 60; i++) {
            assertEquals(422, as("throttled").upload(MEDIA, "x.jpg", junk).statusCode());
        }
        assertEquals(429, as("throttled").upload(MEDIA, "x.jpg", junk).statusCode());
        // Others are not affected.
        assertEquals(422, as("author2").upload(MEDIA, "x.jpg", junk).statusCode());
    }

    @Test
    void listFiltersAndPages() throws IOException {
        upload("editor", P + "filter-bild", "plain.webp", "public");
        assertEquals(201, as("editor").upload(MEDIA, P + "filter-dokument.pdf",
                unique(de.mwmrs.nexura.core.media.Fixtures.pdf())).statusCode());
        ExtractableResponse<Response> images = as("editor").get(MEDIA + "?kind=image&q=" + P + "filter");
        assertEquals(List.of("image/webp"), images.jsonPath().getList("items.mimeType"));
        assertEquals(422, as("editor").get(MEDIA + "?kind=video").statusCode());
        assertEquals(422, as("editor").get(MEDIA + "?size=101").statusCode());
        ExtractableResponse<Response> page = as("editor").get(MEDIA + "?size=1&page=1");
        assertEquals(1, page.jsonPath().getList("items").size());
        assertTrue(page.jsonPath().getLong("total") >= 1);
    }

    // Helpers

    private Browser as(String name) {
        return browsers.get(name);
    }

    /** Uploads a fixture under a unique name (as alt text, to tell uploads apart) and returns its ID. */
    private UUID upload(String who, String alt, String fixture, String visibility) throws IOException {
        ExtractableResponse<Response> created = as(who).upload(MEDIA, fixture,
                unique(de.mwmrs.nexura.core.media.Fixtures.read(fixture)), "alt", alt,
                "visibility", visibility);
        assertEquals(201, created.statusCode(), created.asString());
        return UUID.fromString(created.jsonPath().getString("id"));
    }

    /** A unique trailer makes every upload a distinct file; it does not survive re-encoding. */
    private static byte[] unique(byte[] data) {
        byte[] trailer = ("\n" + UUID.randomUUID()).getBytes(StandardCharsets.US_ASCII);
        byte[] result = new byte[data.length + trailer.length];
        System.arraycopy(data, 0, result, 0, data.length);
        System.arraycopy(trailer, 0, result, data.length, trailer.length);
        return result;
    }

    private boolean listed(String who, UUID id) {
        return as(who).get(MEDIA + "?size=100").jsonPath().getList("items.id").contains(id.toString());
    }
}

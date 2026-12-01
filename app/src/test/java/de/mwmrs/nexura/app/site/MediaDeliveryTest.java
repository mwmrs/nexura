package de.mwmrs.nexura.app.site;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.app.testing.Accounts;
import de.mwmrs.nexura.app.testing.Browser;
import de.mwmrs.nexura.app.testing.Fixtures;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.content.AclPermission;
import de.mwmrs.nexura.core.content.ContentAcl.PrincipalType;
import de.mwmrs.nexura.core.content.ContentStatus;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.content.Visibility;
import de.mwmrs.nexura.core.media.FileSignature;
import de.mwmrs.nexura.core.media.MediaFormat;
import de.mwmrs.nexura.core.testing.GarageTestResource;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import de.mwmrs.nexura.core.testing.VipsTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

/** {@code /media/{publicId}/{variant}}: who may fetch what, caching, PDFs and variants (SPEC §6.3, §11). */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
@WithTestResource(GarageTestResource.class)
@WithTestResource(VipsTestResource.class)
class MediaDeliveryTest {

    private static final String P = "mdel-";
    private static final String IMMUTABLE = "public, max-age=31536000, immutable";
    private static final String NO_STORE = "private, no-store";
    private static final AtomicInteger SEED = new AtomicInteger();
    private static final Set<String> VIEWERS = Set.of("anonymous", "member", "member2", "contributor", "author",
            "author2", "editor", "admin");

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
                "author2", Role.AUTHOR, "contributor", Role.CONTRIBUTOR, "member", Role.MEMBER,
                "member2", Role.MEMBER).entrySet()) {
            long id = accounts.create(P + entry.getKey(), entry.getValue(), true);
            users.put(entry.getKey(), id);
            signedIn.put(entry.getKey(), accounts.signedIn(P + entry.getKey(), id));
        }
        signedIn.put("anonymous", new Browser());
        ids = users;
        browsers = signedIn;
    }

    @Test
    void publicMediaAreOpenToEveryoneAndCachedForGood() {
        UUID id = upload("author", de.mwmrs.nexura.core.media.Fixtures.uniquePng(400, 300), "public");
        for (String viewer : VIEWERS) {
            ExtractableResponse<Response> response = as(viewer).get(original(id, "png"));
            assertEquals(200, response.statusCode(), viewer);
            assertEquals("image/png", response.contentType(), viewer);
            assertEquals(IMMUTABLE, response.header("Cache-Control"), viewer);
            assertEquals("nosniff", response.header("X-Content-Type-Options"));
        }
    }

    @Test
    void protectedMediaWithoutReferenceOnlyForTheUploaderAndManagers() {
        UUID id = upload("author", de.mwmrs.nexura.core.media.Fixtures.uniquePng(400, 300), "protected");
        assertVisibleTo(id, Set.of("author", "editor", "admin"));
        assertEquals(NO_STORE, as("author").get(original(id, "png")).header("Cache-Control"));
    }

    @Test
    void protectedMediaFollowTheContentThatRefersToThem() {
        UUID inPublic = upload("author", de.mwmrs.nexura.core.media.Fixtures.uniquePng(400, 300), "protected");
        long publicPost = post("public", Visibility.PUBLIC, ids.get("editor"), ContentStatus.PUBLISHED);
        fixtures.contentMedia(publicPost, inPublic);
        assertVisibleTo(inPublic, VIEWERS);
        assertEquals(NO_STORE, as("anonymous").get(original(inPublic, "png")).header("Cache-Control"));

        UUID inMembers = upload("author", de.mwmrs.nexura.core.media.Fixtures.uniquePng(400, 300), "protected");
        fixtures.contentMedia(post("members", Visibility.MEMBERS, ids.get("editor"), ContentStatus.PUBLISHED),
                inMembers);
        assertVisibleTo(inMembers, Set.of("member", "member2", "contributor", "author", "author2", "editor", "admin"));

        UUID inRestricted = upload("author", de.mwmrs.nexura.core.media.Fixtures.uniquePng(400, 300), "protected");
        long restricted = post("restricted", Visibility.RESTRICTED, ids.get("admin"), ContentStatus.PUBLISHED);
        fixtures.acl(restricted, PrincipalType.USER, ids.get("member2"), AclPermission.READ);
        fixtures.contentMedia(restricted, inRestricted);
        assertVisibleTo(inRestricted, Set.of("member2", "author", "editor", "admin"));

        // A draft shows its media only to those who may edit it, not to readers of the visibility.
        UUID inDraft = upload("author", de.mwmrs.nexura.core.media.Fixtures.uniquePng(400, 300), "protected");
        fixtures.contentMedia(post("draft", Visibility.PUBLIC, ids.get("author2"), ContentStatus.DRAFT), inDraft);
        assertVisibleTo(inDraft, Set.of("author", "author2", "editor", "admin"));

        // Scheduled content is not live yet.
        UUID inScheduled = upload("author", de.mwmrs.nexura.core.media.Fixtures.uniquePng(400, 300), "protected");
        long scheduled = post("scheduled", Visibility.PUBLIC, ids.get("author2"), ContentStatus.SCHEDULED);
        fixtures.publishedAt(scheduled, OffsetDateTime.now().plusDays(1));
        fixtures.contentMedia(scheduled, inScheduled);
        assertVisibleTo(inScheduled, Set.of("author", "author2", "editor", "admin"));
    }

    @Test
    void deletedAndUnknownMediaAnswerWithAnEmpty404() {
        UUID id = upload("author", de.mwmrs.nexura.core.media.Fixtures.uniquePng(400, 300), "public");
        long version = as("editor").get("/api/v1/media/" + id).jsonPath().getLong("version");
        assertEquals(204, as("editor").api("DELETE", "/api/v1/media/" + id, null, "\"" + version + "\"")
                .statusCode());
        for (String path : List.of(original(id, "png"), original(UUID.randomUUID(), "png"),
                "/media/kein-uuid/original.png", "/media/" + id.toString().toUpperCase() + "/original.png")) {
            ExtractableResponse<Response> missing = as("admin").get(path);
            assertEquals(404, missing.statusCode(), path);
            assertEquals(NO_STORE, missing.header("Cache-Control"), path);
            assertEquals("", missing.asString(), path);
        }
    }

    @Test
    void pdfsAreDownloadedInASandbox() {
        byte[] pdf = de.mwmrs.nexura.core.media.Fixtures.uniquePdf();
        UUID id = UUID.fromString(as("editor").upload("/api/v1/media", "Satzung (2026).pdf", pdf,
                "visibility", "public")
                .jsonPath().getString("id"));
        ExtractableResponse<Response> response = as("anonymous").get(original(id, "pdf"));
        assertEquals(200, response.statusCode());
        assertEquals("application/pdf", response.contentType());
        assertEquals("sandbox", response.header("Content-Security-Policy"));
        assertEquals("attachment; filename=\"Satzung _2026_.pdf\"; filename*=UTF-8''Satzung%20%282026%29.pdf",
                response.header("Content-Disposition"));
        assertArrayEquals(pdf, response.asByteArray());
        assertEquals(404, as("anonymous").get("/media/" + id + "/w320.webp").statusCode());
    }

    @Test
    void variantsAreWebpOfTheRequestedWidthAndKeptInTheBucket() {
        UUID id = upload("author", de.mwmrs.nexura.core.media.Fixtures.uniquePng(700, 350), "public");
        String key = "media/" + id + "/w640.webp";
        assertTrue(object(key).isEmpty());

        ExtractableResponse<Response> first = as("anonymous").get("/media/" + id + "/w640.webp");
        assertEquals(200, first.statusCode());
        assertEquals("image/webp", first.contentType());
        assertEquals(IMMUTABLE, first.header("Cache-Control"));
        byte[] variant = first.asByteArray();
        assertEquals(Optional.of(MediaFormat.WEBP), FileSignature.detect(variant));
        assertEquals(640, webpWidth(variant));
        assertArrayEquals(variant, object(key).orElseThrow());

        ExtractableResponse<Response> again = as("anonymous").get("/media/" + id + "/w640.webp");
        assertArrayEquals(variant, again.asByteArray());
        String etag = again.header("ETag");
        assertEquals(304, given().header("If-None-Match", etag).get("/media/" + id + "/w640.webp").statusCode());

        // Not in the list, not narrower than the original, wrong format or extension.
        for (String variantName : List.of("w500.webp", "w960.webp", "w320.jpg", "w0320.webp", "original.jpg",
                "original.PNG", "w320.webp/x")) {
            assertEquals(404, as("anonymous").get("/media/" + id + "/" + variantName).statusCode(), variantName);
        }
    }

    @Test
    void protectedVariantsAreNeverCached() {
        UUID id = upload("author", de.mwmrs.nexura.core.media.Fixtures.uniquePng(700, 350), "protected");
        assertEquals(404, as("anonymous").get("/media/" + id + "/w320.webp").statusCode());
        ExtractableResponse<Response> response = as("author").get("/media/" + id + "/w320.webp");
        assertEquals(200, response.statusCode());
        assertEquals(NO_STORE, response.header("Cache-Control"));
    }

    @Test
    void downloadNamesKeepUnicodeOnlyInTheEncodedForm() {
        assertEquals("attachment; filename=\"Satzung f_r _.pdf\"; filename*=UTF-8''Satzung%20f%C3%BCr%20%C3%96.pdf",
                MediaResource.attachment("Satzung für Ö.pdf"));
        assertEquals("attachment; filename=\"a__b_c.pdf\"; filename*=UTF-8''a%0D%0Ab%3Bc.pdf",
                MediaResource.attachment("a\r\nb;c.pdf"));
    }

    // Helpers

    private void assertVisibleTo(UUID id, Set<String> allowed) {
        for (String viewer : VIEWERS) {
            int expected = allowed.contains(viewer) ? 200 : 404;
            assertEquals(expected, as(viewer).get(original(id, "png")).statusCode(), viewer);
        }
    }

    private long post(String slug, Visibility visibility, long authorId, ContentStatus status) {
        return fixtures.content(ContentType.POST, P + slug + "-" + SEED.incrementAndGet(), visibility, authorId, null,
                false, null, status, OffsetDateTime.parse("2000-01-01T00:00:00Z"));
    }

    private UUID upload(String user, byte[] image, String visibility) {
        ExtractableResponse<Response> created = as(user).upload("/api/v1/media", "bild.png", image,
                "visibility", visibility);
        assertEquals(201, created.statusCode(), created.asString());
        return UUID.fromString(created.jsonPath().getString("id"));
    }

    private Optional<byte[]> object(String key) {
        try {
            return Optional.of(s3.getObjectAsBytes(r -> r.bucket(GarageTestResource.BUCKET).key(key)).asByteArray());
        } catch (NoSuchKeyException e) {
            return Optional.empty();
        }
    }

    private static String original(UUID id, String extension) {
        return "/media/" + id + "/original." + extension;
    }

    private static Browser as(String viewer) {
        return browsers.get(viewer);
    }

    /** Width from the first chunk of a WebP: lossy (VP8), lossless (VP8L) or extended (VP8X). */
    static int webpWidth(byte[] webp) {
        String chunk = new String(webp, 12, 4, StandardCharsets.US_ASCII);
        return switch (chunk) {
            case "VP8 " -> (webp[26] & 0xff | (webp[27] & 0xff) << 8) & 0x3fff;
            case "VP8L" -> 1 + ((webp[21] & 0xff) | (webp[22] & 0x3f) << 8);
            case "VP8X" -> 1 + ((webp[24] & 0xff) | (webp[25] & 0xff) << 8 | (webp[26] & 0xff) << 16);
            default -> throw new AssertionError("unknown WebP chunk " + chunk);
        };
    }
}

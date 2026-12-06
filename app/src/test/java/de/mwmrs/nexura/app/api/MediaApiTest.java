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
    void theOverviewReportsTheBucketAsReachable() {
        var response = browsers.get("admin").get("/api/v1/overview");
        assertEquals(200, response.statusCode(), response.body().asString());
        assertTrue(response.jsonPath().getBoolean("system.storage.reachable"));
        assertEquals("media", response.jsonPath().getString("system.storage.bucket"));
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
        assertEquals("protected", created.jsonPath().getString("visibility"));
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
    void audioAndVideoAreStoredUnchanged() {
        byte[] mp3 = de.mwmrs.nexura.core.media.Fixtures.uniqueMp3(5000);
        // Name and client type do not matter.
        ExtractableResponse<Response> created = as("editor").upload(MEDIA, "Folge 1.jpg", mp3);
        assertEquals(201, created.statusCode(), created.asString());
        assertEquals("audio/mpeg", created.jsonPath().getString("mimeType"));
        assertNull(created.jsonPath().get("width"));
        assertNull(created.jsonPath().get("thumbnailUrl"));
        String id = created.jsonPath().getString("id");
        assertArrayEquals(mp3, s3.getObjectAsBytes(r -> r.bucket(GarageTestResource.BUCKET)
                .key("media/" + id + "/original.mp3")).asByteArray());
        assertEquals("video/mp4", as("editor").upload(MEDIA, "film.mp4",
                de.mwmrs.nexura.core.media.Fixtures.mp4("mp42")).jsonPath().getString("mimeType"));
        // QuickTime and Matroska are not accepted.
        assertEquals(422, as("editor").upload(MEDIA, "film.mp4",
                de.mwmrs.nexura.core.media.Fixtures.mp4("qt  ")).statusCode());
        assertEquals(422, as("editor").upload(MEDIA, "film.webm",
                de.mwmrs.nexura.core.media.Fixtures.ebml("matroska")).statusCode());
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
        assertEquals("must be a JPEG, PNG, GIF, WebP, PDF, MP3, M4A, MP4 or WebM file", as("author2")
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
    void protectedMediaOfReadableContentAreInTheLibrary() throws IOException {
        UUID image = upload("author", P + "im-beitrag", "plain.webp", "protected");
        long post = fixtures.content(ContentType.POST, P + "fuer-mitglieder", Visibility.MEMBERS, ids.get("editor"),
                null, false, null);
        fixtures.contentMedia(post, image);
        for (String reader : List.of("author2", "contributor")) {
            assertTrue(listed(reader, image), reader);
            assertEquals(200, as(reader).get(MEDIA + "/" + image).statusCode(), reader);
        }
        // seeing is not changing
        assertEquals(403, as("author2").api("PUT", MEDIA + "/" + image, Map.of("visibility", "public"), "\"0\"")
                .statusCode());

        UUID secret = upload("author", P + "nur-acl", "alpha.png", "protected");
        fixtures.contentMedia(fixtures.content(ContentType.POST, P + "eingeschraenkt", Visibility.RESTRICTED,
                ids.get("editor"), null, false, null), secret);
        assertFalse(listed("author2", secret));
        assertEquals(404, as("contributor").get(MEDIA + "/" + secret).statusCode());
    }

    @Test
    void uploadsAreProtectedByDefault() throws IOException {
        ExtractableResponse<Response> created = as("author").upload(MEDIA, "ohne-angabe.png",
                de.mwmrs.nexura.core.media.Fixtures.uniquePng(32, 32));
        assertEquals("protected", created.jsonPath().getString("visibility"));
        String url = created.jsonPath().getString("url");
        ExtractableResponse<Response> guest = new Browser().get(url);
        assertEquals(404, guest.statusCode());
        assertEquals("private, no-store", guest.header("Cache-Control"));
        ExtractableResponse<Response> me = as("author").get("/api/v1/auth/me");
        assertEquals("members", me.jsonPath().getString("defaultVisibility"));
        assertEquals("protected", me.jsonPath().getString("defaultMediaVisibility"));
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
    void detailsCarryTheDeliveryUrls() throws IOException {
        // 40 px wide: no variant is narrower, the preview is the original.
        UUID narrow = upload("editor", P + "schmal", "rotated-p3.jpg", "public");
        ExtractableResponse<Response> small = as("editor").get(MEDIA + "/" + narrow);
        assertEquals("/media/" + narrow + "/original.jpg", small.jsonPath().getString("url"));
        assertEquals("/media/" + narrow + "/original.jpg", small.jsonPath().getString("thumbnailUrl"));

        ExtractableResponse<Response> wide = as("editor").upload(MEDIA, "breit.png",
                de.mwmrs.nexura.core.media.Fixtures.uniquePng(800, 600));
        assertEquals(201, wide.statusCode(), wide.asString());
        String id = wide.jsonPath().getString("id");
        assertEquals("/media/" + id + "/w320.webp", wide.jsonPath().getString("thumbnailUrl"));

        ExtractableResponse<Response> pdf = as("editor").upload(MEDIA, "plan.pdf",
                unique(de.mwmrs.nexura.core.media.Fixtures.pdf()));
        assertTrue(pdf.jsonPath().getString("url").endsWith("/original.pdf"));
        assertNull(pdf.jsonPath().get("thumbnailUrl"));
    }

    @Test
    void usageListsVisibleContentAndOnlyCountsTheRest() throws IOException {
        UUID image = upload("editor", P + "verwendung", "plain.webp", "public");
        long live = fixtures.content(ContentType.POST, P + "oeffentlich", Visibility.PUBLIC, ids.get("editor"), null,
                false, null);
        long featured = fixtures.content(ContentType.PAGE, P + "titelseite", Visibility.PUBLIC, ids.get("author"),
                null, false, null);
        long hidden = fixtures.content(ContentType.POST, P + "intern", Visibility.RESTRICTED, ids.get("editor"),
                null, false, null);
        for (long content : List.of(live, featured, hidden)) {
            fixtures.contentMedia(content, image);
        }
        fixtures.featuredMedia(featured, image);
        String path = MEDIA + "/" + image + "/usage";

        ExtractableResponse<Response> editor = as("editor").get(path);
        assertEquals(200, editor.statusCode());
        assertEquals(3, editor.jsonPath().getLong("total"));
        assertEquals(0, editor.jsonPath().getLong("hidden"));

        ExtractableResponse<Response> author = as("author").get(path);
        assertEquals(2, author.jsonPath().getLong("total"));
        assertEquals(1, author.jsonPath().getLong("hidden"));
        assertFalse(author.jsonPath().getList("items.title").contains(P + "intern"));
        Map<String, Object> page = author.jsonPath().getMap("items.find { it.id == " + featured + " }");
        assertEquals("page", page.get("type"));
        assertEquals("published", page.get("status"));
        assertEquals(true, page.get("featured"));
        assertEquals(false, author.jsonPath().getBoolean("items.find { it.id == " + live + " }.featured"));

        // A featured image without a content_media row (saved before M4.3) counts as well, as for delete.
        UUID titleOnly = upload("editor", P + "nur-titelbild", "cmyk.jpg", "public");
        long old = fixtures.content(ContentType.POST, P + "alt", Visibility.PUBLIC, ids.get("editor"), null, false,
                null);
        fixtures.featuredMedia(old, titleOnly);
        ExtractableResponse<Response> featuredOnly = as("editor").get(MEDIA + "/" + titleOnly + "/usage");
        assertEquals(1, featuredOnly.jsonPath().getLong("total"));
        assertTrue(featuredOnly.jsonPath().getBoolean("items[0].featured"));

        UUID secret = upload("author", P + "geheim-verwendet", "alpha.png", "protected");
        assertEquals(404, as("author2").get(MEDIA + "/" + secret + "/usage").statusCode());
        assertEquals(403, as("member").get(path).statusCode());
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
        assertEquals(201, as("editor").upload(MEDIA, P + "filter-folge.mp3",
                de.mwmrs.nexura.core.media.Fixtures.uniqueMp3(5000)).statusCode());
        assertEquals(201, as("editor").upload(MEDIA, P + "filter-film.mp4",
                de.mwmrs.nexura.core.media.Fixtures.mp4("isom")).statusCode());
        for (var kind : Map.of("image", "image/webp", "audio", "audio/mpeg", "video", "video/mp4",
                "pdf", "application/pdf").entrySet()) {
            assertEquals(List.of(kind.getValue()), as("editor").get(MEDIA + "?kind=" + kind.getKey() + "&q=" + P
                    + "filter").jsonPath().getList("items.mimeType"));
        }
        assertEquals(422, as("editor").get(MEDIA + "?kind=text").statusCode());
        assertEquals(422, as("editor").get(MEDIA + "?size=101").statusCode());
        ExtractableResponse<Response> page = as("editor").get(MEDIA + "?size=1&page=1");
        assertEquals(1, page.jsonPath().getList("items").size());
        assertTrue(page.jsonPath().getLong("total") >= 1);
    }

    @Test
    void publicImagesMayGoToTheAiByDefault() throws IOException {
        ExtractableResponse<Response> open = as("admin").get(MEDIA + "/" + upload("admin", P + "ki-offen",
                "plain.webp", "public"));
        assertTrue(open.jsonPath().getBoolean("aiAllowed"));
        assertFalse(open.jsonPath().getBoolean("altAi"));
        assertTrue(open.jsonPath().getBoolean("permissions.aiAllowed"));
        assertFalse(as("author").get(MEDIA + "/" + open.jsonPath().getString("id")).jsonPath()
                .getBoolean("permissions.aiAllowed"));
        assertFalse(as("admin").get(MEDIA + "/" + upload("admin", P + "ki-geschuetzt", "plain.webp", "protected"))
                .jsonPath().getBoolean("aiAllowed"));
        ExtractableResponse<Response> pdf = as("admin").upload(MEDIA, "ki.pdf",
                unique(de.mwmrs.nexura.core.media.Fixtures.pdf()), "visibility", "public");
        assertFalse(pdf.jsonPath().getBoolean("aiAllowed"));
        assertFalse(pdf.jsonPath().getBoolean("permissions.aiAllowed"));
    }

    @Test
    void onlyAdminsAndEditorsAllowAiProcessingAndTheVersionStays() throws IOException {
        String prefix = P + "freigabe-" + UUID.randomUUID();
        UUID first = upload("admin", prefix, "plain.webp", "protected");
        UUID second = upload("admin", prefix, "alpha.png", "protected");
        UUID pdf = UUID.fromString(as("admin").upload(MEDIA, "freigabe.pdf",
                unique(de.mwmrs.nexura.core.media.Fixtures.pdf()), "alt", prefix).jsonPath().getString("id"));
        String path = MEDIA + "/ai-allowed";
        Map<String, Object> allowFirst = Map.of("allowed", true, "ids", List.of(first.toString()));
        assertEquals(403, as("author").api("PUT", path, allowFirst, null).statusCode());
        assertEquals(403, as("contributor").api("PUT", path, allowFirst, null).statusCode());

        assertEquals(1, as("editor").api("PUT", path, allowFirst, null).jsonPath().getInt("changed"));
        assertEquals(0, as("editor").api("PUT", path, allowFirst, null).jsonPath().getInt("changed"));
        ExtractableResponse<Response> changed = as("editor").get(MEDIA + "/" + first);
        assertTrue(changed.jsonPath().getBoolean("aiAllowed"));
        assertEquals("\"0\"", changed.header("ETag"), "the flag leaves the version alone");

        // Not for other kinds of media.
        assertEquals(0, as("admin").api("PUT", path, Map.of("allowed", true, "ids", List.of(pdf.toString())),
                null).jsonPath().getInt("changed"));

        // All images that match the filter: here the second one.
        ExtractableResponse<Response> all = as("admin").api("PUT", path + "?q=" + prefix + "&aiAllowed=false",
                Map.of("allowed", true, "all", true), null);
        assertEquals(1, all.jsonPath().getInt("changed"), all.asString());
        assertTrue(as("admin").get(MEDIA + "/" + second).jsonPath().getBoolean("aiAllowed"));
        assertEquals(List.of(), as("admin").get(MEDIA + "?q=" + prefix + "&kind=image&aiAllowed=false")
                .jsonPath().getList("items"));

        assertEquals(422, as("admin").api("PUT", path, Map.of("allowed", true), null).statusCode());
        assertEquals(422, as("admin").api("PUT", path, Map.of("allowed", true, "all", true, "ids", List.of()), null)
                .statusCode());
        assertEquals(422, as("admin").api("PUT", path, Map.of("ids", List.of()), null).statusCode());
        List<String> many = java.util.stream.Stream.generate(() -> UUID.randomUUID().toString()).limit(501).toList();
        assertEquals(422, as("admin").api("PUT", path, Map.of("allowed", true, "ids", many), null).statusCode());
    }

    @Test
    void aPersonChangingTheTextDropsTheAiMark() throws IOException {
        String alt = P + "ki-text-" + UUID.randomUUID();
        UUID id = upload("admin", alt, "plain.webp", "public");
        fixtures.altAi(id);
        String path = MEDIA + "/" + id;
        assertTrue(as("admin").get(path).jsonPath().getBoolean("altAi"));
        assertEquals(List.of(id.toString()), as("admin").get(MEDIA + "?altAi=true&q=" + alt).jsonPath()
                .getList("items.id"));

        // Caption and visibility are not the text.
        ExtractableResponse<Response> caption = as("admin").api("PUT", path,
                Map.of("alt", alt, "caption", "Neu", "visibility", "protected"), "\"0\"");
        assertTrue(caption.jsonPath().getBoolean("altAi"), caption.asString());
        ExtractableResponse<Response> text = as("admin").api("PUT", path,
                Map.of("alt", alt + " bearbeitet", "visibility", "protected"), "\"1\"");
        assertFalse(text.jsonPath().getBoolean("altAi"));
    }

    /** #101: without key and model nothing goes out, and the admin knows why. */
    @Test
    void aiSuggestionsNeedAKeyAndAModel() throws IOException {
        ExtractableResponse<Response> me = as("admin").get("/api/v1/auth/me");
        assertFalse(me.jsonPath().getBoolean("ai.key"));
        assertFalse(me.jsonPath().getBoolean("ai.model"));
        UUID image = upload("admin", P + "ohne-ki", "plain.webp", "public");
        ExtractableResponse<Response> refused = as("admin").api("POST", MEDIA + "/" + image + "/alt-suggestion", null,
                null);
        assertEquals(409, refused.statusCode());
        assertEquals("urn:nexura:problem:ai-not-configured", refused.jsonPath().getString("type"));
    }

    @Test
    void stockAndMissingAltFilters() {
        String marker = UUID.randomUUID().toString();
        ExtractableResponse<Response> stock = as("admin").upload(MEDIA, "frau-am-meer-" + marker + "-unsplash.png",
                de.mwmrs.nexura.core.media.Fixtures.uniquePng(16, 16));
        ExtractableResponse<Response> camera = as("admin").upload(MEDIA, "IMG_" + marker + ".png",
                de.mwmrs.nexura.core.media.Fixtures.uniquePng(16, 16), "alt", "Kamera");
        String stockId = stock.jsonPath().getString("id");
        String cameraId = camera.jsonPath().getString("id");
        assertEquals(List.of(stockId), as("admin").get(MEDIA + "?stock=true&q=" + marker).jsonPath()
                .getList("items.id"));
        assertEquals(List.of(cameraId), as("admin").get(MEDIA + "?stock=false&q=" + marker).jsonPath()
                .getList("items.id"));
        assertEquals(List.of(stockId), as("admin").get(MEDIA + "?altMissing=true&q=" + marker).jsonPath()
                .getList("items.id"));
        assertEquals(List.of(cameraId), as("admin").get(MEDIA + "?altMissing=false&q=" + marker).jsonPath()
                .getList("items.id"));
        assertEquals(422, as("admin").get(MEDIA + "?stock=vielleicht").statusCode());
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

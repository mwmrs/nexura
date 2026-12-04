package de.mwmrs.nexura.app.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.app.testing.Accounts;
import de.mwmrs.nexura.app.testing.Browser;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.testing.GarageTestResource;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import de.mwmrs.nexura.core.testing.VipsTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Saving content derives {@code content_media} from the body and the featured image; new
 * references must be media the saving user sees in the library (SPEC §5.2, §11).
 */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
@WithTestResource(GarageTestResource.class)
@WithTestResource(VipsTestResource.class)
class ContentMediaTest {

    private static final String P = "cmed-";
    private static final String CONTENTS = "/api/v1/contents";

    @Inject
    Accounts accounts;

    @Inject
    EntityManager entityManager;

    private static Map<String, Browser> browsers;

    @BeforeEach
    void signIn() {
        if (browsers != null) {
            return;
        }
        Map<String, Browser> signedIn = new HashMap<>();
        for (var entry : Map.of("editor", Role.EDITOR, "author", Role.AUTHOR, "author2", Role.AUTHOR).entrySet()) {
            long id = accounts.create(P + entry.getKey(), entry.getValue(), true);
            signedIn.put(entry.getKey(), accounts.signedIn(P + entry.getKey(), id));
        }
        browsers = signedIn;
    }

    @Test
    void savingRecordsTheMediaOfBodyAndFeaturedImage() {
        UUID image = upload("author", "public");
        UUID gallery = upload("author", "protected");
        UUID featured = upload("author", "public");
        ExtractableResponse<Response> created = as("author").api("POST", CONTENTS, Map.of("type", "post",
                "title", P + "mit Bildern", "body", body(image, gallery), "featuredMediaId", featured), null);
        assertEquals(201, created.statusCode(), created.asString());
        long id = created.jsonPath().getLong("id");
        assertEquals(featured.toString(), created.jsonPath().getString("featuredMediaId"));
        assertEquals(List.of(image, gallery, featured), references(id));

        // The featured image is cleared when omitted, like the other optional fields.
        ExtractableResponse<Response> updated = as("author").api("PUT", CONTENTS + "/" + id,
                Map.of("type", "post", "title", P + "mit Bildern", "body", body(image, null)), created.header("ETag"));
        assertEquals(200, updated.statusCode(), updated.asString());
        assertNull(updated.jsonPath().get("featuredMediaId"));
        assertEquals(List.of(image), references(id));
    }

    @Test
    void someoneElsesProtectedMediumCannotBeAddedButStaysWhenAlreadyThere() {
        UUID foreign = upload("author2", "protected");
        ExtractableResponse<Response> refused = as("author").api("POST", CONTENTS, Map.of("type", "post",
                "title", P + "fremd", "body", body(foreign, null)), null);
        assertEquals(422, refused.statusCode());
        assertEquals("body", refused.jsonPath().getString("errors[0].field"));
        assertEquals("refers to an unknown medium", refused.jsonPath().getString("errors[0].message"));
        ExtractableResponse<Response> featured = as("author").api("POST", CONTENTS, Map.of("type", "post",
                "title", P + "fremd", "featuredMediaId", foreign), null);
        assertEquals(422, featured.statusCode());
        assertEquals("featuredMediaId", featured.jsonPath().getString("errors[0].field"));
        assertEquals(422, as("author").api("POST", CONTENTS, Map.of("type", "post", "title", P + "unbekannt",
                "body", body(UUID.randomUUID(), null)), null).statusCode());

        // An editor adds it to the author's post; the author can still save the post.
        ExtractableResponse<Response> own = as("author").api("POST", CONTENTS, Map.of("type", "post",
                "title", P + "eigen"), null);
        long id = own.jsonPath().getLong("id");
        ExtractableResponse<Response> byEditor = as("editor").api("PUT", CONTENTS + "/" + id, Map.of("type", "post",
                "title", P + "eigen", "body", body(foreign, null), "featuredMediaId", foreign), own.header("ETag"));
        assertEquals(200, byEditor.statusCode(), byEditor.asString());
        ExtractableResponse<Response> byAuthor = as("author").api("PUT", CONTENTS + "/" + id, Map.of("type", "post",
                "title", P + "eigen, geändert", "body", body(foreign, null), "featuredMediaId", foreign),
                byEditor.header("ETag"));
        assertEquals(200, byAuthor.statusCode(), byAuthor.asString());
        assertEquals(List.of(foreign), references(id));
    }

    @Test
    void linkedMediaAreReferencesAndOpenToReaders() {
        UUID pdf = uploadPdf("author");
        ExtractableResponse<Response> created = as("author").api("POST", CONTENTS, Map.of("type", "post",
                "title", P + "mit Link", "status", "published", "visibility", "members", "body", link(pdf)), null);
        assertEquals(201, created.statusCode(), created.asString());
        assertEquals(List.of(pdf), references(created.jsonPath().getLong("id")));
        String url = "/media/" + pdf + "/original.pdf";
        ExtractableResponse<Response> guest = new Browser().get(url);
        assertEquals(404, guest.statusCode());
        assertEquals("", guest.asString());
        assertEquals("private, no-store", guest.header("Cache-Control"));
        ExtractableResponse<Response> reader = as("author2").get(url);
        assertEquals(200, reader.statusCode());
        assertEquals("private, no-store", reader.header("Cache-Control"));
        assertEquals(409, as("editor").api("DELETE", "/api/v1/media/" + pdf, null, "\"0\"").statusCode());
    }

    /** SPEC §6.2: without a given visibility, guests see neither the content nor its media anywhere. */
    @Test
    void newContentAndItsMediaAreHiddenFromGuestsUntilReleased() {
        UUID image = UUID.fromString(as("author").upload("/api/v1/media", "bild.png",
                de.mwmrs.nexura.core.media.Fixtures.uniquePng(64, 48)).jsonPath().getString("id"));
        String word = "schnabeltier" + System.nanoTime();
        ExtractableResponse<Response> created = as("author").api("POST", CONTENTS, Map.of("type", "post",
                "title", word, "slug", word, "status", "published", "body", body(image, null)), null);
        assertEquals(201, created.statusCode(), created.asString());
        assertEquals("members", created.jsonPath().getString("visibility"));
        String url = "/media/" + image + "/original.png";
        Browser guest = new Browser();
        assertEquals(404, guest.get(url).statusCode());
        assertEquals(200, as("author2").get(url).statusCode());
        for (String path : List.of("/", "/feed", "/sitemap.xml")) {
            assertFalse(guest.get(path).asString().contains(word), path);
        }
        assertFalse(guest.get("/search?q=" + word).asString().contains("/" + word), "search");

        // Released, the protected image follows; withdrawn, it is hidden again at once.
        String path = CONTENTS + "/" + created.jsonPath().getLong("id");
        ExtractableResponse<Response> released = as("author").api("PUT", path, Map.of("type", "post", "title", word,
                "visibility", "public", "body", body(image, null)), created.header("ETag"));
        assertEquals(200, released.statusCode(), released.asString());
        ExtractableResponse<Response> open = guest.get(url);
        assertEquals(200, open.statusCode());
        assertEquals("private, no-store", open.header("Cache-Control"));
        assertTrue(guest.get("/feed").asString().contains(word));
        ExtractableResponse<Response> withdrawn = as("author").api("PUT", path, Map.of("type", "post", "title", word,
                "visibility", "members", "body", body(image, null)), released.header("ETag"));
        assertEquals(200, withdrawn.statusCode(), withdrawn.asString());
        assertEquals(404, guest.get(url).statusCode());
        assertFalse(guest.get("/feed").asString().contains(word));
    }

    @Test
    void aLinkToSomeoneElsesProtectedMediumUnlocksNothing() {
        UUID foreign = uploadPdf("author2");
        ExtractableResponse<Response> created = as("author").api("POST", CONTENTS, Map.of("type", "post",
                "title", P + "fremder Link", "body", link(foreign)), null);
        assertEquals(201, created.statusCode(), created.asString());
        long id = created.jsonPath().getLong("id");
        assertEquals(List.of(), references(id));

        // Not even when an editor, who sees every medium, saves the text that contains the link.
        ExtractableResponse<Response> byEditor = as("editor").api("PUT", CONTENTS + "/" + id, Map.of("type", "post",
                "title", P + "fremder Link", "body", link(foreign)), created.header("ETag"));
        assertEquals(200, byEditor.statusCode(), byEditor.asString());
        assertEquals(List.of(), references(id));
        assertEquals(404, as("author").get("/media/" + foreign + "/original.pdf").statusCode());

        // An editor who adds the link means it; it then stays when the author saves.
        ExtractableResponse<Response> empty = as("editor").api("PUT", CONTENTS + "/" + id, Map.of("type", "post",
                "title", P + "ohne Link", "body", body(upload("editor", "public"), null)), byEditor.header("ETag"));
        ExtractableResponse<Response> added = as("editor").api("PUT", CONTENTS + "/" + id, Map.of("type", "post",
                "title", P + "mit Link", "body", link(foreign)), empty.header("ETag"));
        assertEquals(List.of(foreign), references(id));
        assertEquals(200, as("author").api("PUT", CONTENTS + "/" + id, Map.of("type", "post",
                "title", P + "geändert", "body", link(foreign)), added.header("ETag")).statusCode());
        assertEquals(List.of(foreign), references(id));
    }

    @Test
    void thePageShowsTheFeaturedImageAndTheBodyWithSrcset() {
        UUID image = upload("author", "public");
        UUID featured = upload("author", "public");
        ExtractableResponse<Response> created = as("author").api("POST", CONTENTS, Map.of("type", "page",
                "title", P + "Bilderseite", "slug", P + "bilderseite", "status", "published", "visibility", "public",
                "body", body(image, null), "featuredMediaId", featured), null);
        assertEquals(201, created.statusCode(), created.asString());
        String html = new Browser().get("/" + P + "bilderseite").asString();
        assertTrue(html.contains("<figure class=\"entry-image\"><img src=\"/media/" + featured + "/original.png\""),
                html);
        assertTrue(html.contains("fetchpriority=\"high\""), html);
        assertTrue(html.contains("srcset=\"/media/" + image + "/original.png 64w\""), html);
        assertTrue(html.contains("alt=\"Ein Bild\""), html);
    }

    /** #101: the default theme marks a featured image whose alt text an AI wrote. */
    @Test
    void anAiWrittenFeaturedImageIsMarked() {
        UUID featured = upload("author", "public");
        ExtractableResponse<Response> created = as("author").api("POST", CONTENTS, Map.of("type", "page",
                "title", P + "KI-Bild", "slug", P + "ki-bild", "status", "published", "visibility", "public",
                "featuredMediaId", featured), null);
        assertEquals(201, created.statusCode(), created.asString());
        assertFalse(new Browser().get("/" + P + "ki-bild").asString().contains("nx-alt-ai"));
        QuarkusTransaction.requiringNew().run(() -> entityManager.createNativeQuery(
                        "UPDATE media SET alt_text = 'Ein Bild', alt_ai = true WHERE public_id = ?1")
                .setParameter(1, featured)
                .executeUpdate());
        String html = new Browser().get("/" + P + "ki-bild").asString();
        String figure = html.substring(html.indexOf("<figure class=\"entry-image\">"));
        figure = figure.substring(0, figure.indexOf("</figure>"));
        assertTrue(figure.contains("<span class=\"nx-alt-ai\" title=\"Beschreibung von KI erstellt\">"), figure);
        assertTrue(figure.contains("<span class=\"nx-sr-only\">Bildbeschreibung von KI erstellt</span>"), figure);
    }

    /** SPEC §8.3: a public featured image becomes the link preview, a protected one never does. */
    @Test
    void onlyPublicFeaturedImagesBecomeTheLinkPreview() {
        UUID shared = upload("author", "public");
        assertEquals(201, as("author").api("POST", CONTENTS, Map.of("type", "page", "title", P + "Vorschaubild",
                "slug", P + "vorschaubild", "status", "published", "visibility", "public", "featuredMediaId", shared), null).statusCode());
        String html = new Browser().get("/" + P + "vorschaubild").asString();
        assertTrue(html.contains("<meta property=\"og:image\" content=\"https://nexura.test/media/" + shared
                + "/original.png\">"), html);
        assertTrue(html.contains("<meta property=\"og:image:width\" content=\"64\">"), html);
        assertTrue(html.contains("<meta name=\"twitter:card\" content=\"summary_large_image\">"), html);

        UUID hidden = upload("author", "protected");
        assertEquals(201, as("author").api("POST", CONTENTS, Map.of("type", "page", "title", P + "Geschützt",
                "slug", P + "geschuetzt", "status", "published", "visibility", "public", "featuredMediaId", hidden), null).statusCode());
        html = new Browser().get("/" + P + "geschuetzt").asString();
        assertFalse(html.contains("og:image"), html);
        assertTrue(html.contains("<meta name=\"twitter:card\" content=\"summary\">"), html);
    }

    @Test
    void theFeaturedImageMustBeAnImage() {
        UUID pdf = UUID.fromString(as("author").upload("/api/v1/media", "a.pdf",
                de.mwmrs.nexura.core.media.Fixtures.uniquePdf()).jsonPath().getString("id"));
        ExtractableResponse<Response> refused = as("author").api("POST", CONTENTS, Map.of("type", "post",
                "title", P + "pdf", "featuredMediaId", pdf), null);
        assertEquals(422, refused.statusCode());
        assertEquals("must be an image", refused.jsonPath().getString("errors[0].message"));
        UUID video = UUID.fromString(as("author").upload("/api/v1/media", "a.mp4",
                de.mwmrs.nexura.core.media.Fixtures.mp4("isom")).jsonPath().getString("id"));
        assertEquals(422, as("author").api("POST", CONTENTS, Map.of("type", "post",
                "title", P + "video", "featuredMediaId", video), null).statusCode());
    }

    @Test
    void usedMediaCannotBeDeleted() {
        UUID image = upload("author", "public");
        assertEquals(201, as("author").api("POST", CONTENTS, Map.of("type", "post", "title", P + "in Gebrauch",
                "body", body(image, null)), null).statusCode());
        ExtractableResponse<Response> refused = as("editor").api("DELETE", "/api/v1/media/" + image, null, "\"0\"");
        assertEquals(409, refused.statusCode());
        assertTrue(refused.asString().contains("media-in-use"));
    }

    @Test
    void audioAndVideoBlocksAreReferences() {
        UUID video = UUID.fromString(as("author").upload("/api/v1/media", "a.mp4",
                de.mwmrs.nexura.core.media.Fixtures.mp4("isom"), "visibility", "protected").jsonPath().getString("id"));
        UUID audio = UUID.fromString(as("author").upload("/api/v1/media", "a.mp3",
                de.mwmrs.nexura.core.media.Fixtures.uniqueMp3(5000), "visibility", "protected").jsonPath()
                .getString("id"));
        Map<String, Object> body = Map.of("type", "doc", "content", List.of(
                Map.of("type", "video", "attrs", Map.of("mediaId", video.toString())),
                Map.of("type", "audio", "attrs", Map.of("mediaId", audio.toString()))));
        ExtractableResponse<Response> created = as("author").api("POST", CONTENTS, Map.of("type", "post",
                "title", P + "av", "body", body), null);
        assertEquals(201, created.statusCode(), created.asString());
        assertEquals(Set.of(video, audio), Set.copyOf(references(created.jsonPath().getLong("id"))));
        assertEquals(409, as("editor").api("DELETE", "/api/v1/media/" + video, null, "\"0\"").statusCode());
        // A protected medium of someone else cannot be put into content.
        assertEquals(422, as("author2").api("POST", CONTENTS, Map.of("type", "post",
                "title", P + "av fremd", "body", body), null).statusCode());
    }

    // Helpers

    private static Map<String, Object> body(UUID image, UUID gallery) {
        List<Object> blocks = new ArrayList<>();
        blocks.add(Map.of("type", "image", "attrs", Map.of("mediaId", image.toString(), "alt", "Ein Bild")));
        if (gallery != null) {
            blocks.add(Map.of("type", "gallery", "attrs", Map.of("mediaIds", List.of(gallery.toString(),
                    image.toString()), "columns", 2)));
        }
        return Map.of("type", "doc", "content", blocks);
    }

    private static Map<String, Object> link(UUID medium) {
        return Map.of("type", "doc", "content", List.of(Map.of("type", "paragraph", "content", List.of(Map.of(
                "type", "text", "text", "Download", "marks", List.of(Map.of("type", "link", "attrs",
                        Map.of("href", "/media/" + medium + "/original.pdf"))))))));
    }

    private UUID uploadPdf(String user) {
        ExtractableResponse<Response> created = as(user).upload("/api/v1/media", "a.pdf",
                de.mwmrs.nexura.core.media.Fixtures.uniquePdf(), "visibility", "protected");
        assertEquals(201, created.statusCode(), created.asString());
        return UUID.fromString(created.jsonPath().getString("id"));
    }

    private List<UUID> references(long contentId) {
        return entityManager.createQuery("select m.publicId from ContentMedia cm, Media m where m.id = cm.mediaId"
                        + " and cm.contentId = :id order by cm.mediaId", UUID.class)
                .setParameter("id", contentId)
                .getResultList();
    }

    private UUID upload(String user, String visibility) {
        ExtractableResponse<Response> created = as(user).upload("/api/v1/media", "bild.png",
                de.mwmrs.nexura.core.media.Fixtures.uniquePng(64, 48), "visibility", visibility);
        assertEquals(201, created.statusCode(), created.asString());
        return UUID.fromString(created.jsonPath().getString("id"));
    }

    private static Browser as(String user) {
        return browsers.get(user);
    }
}

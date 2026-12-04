package de.mwmrs.nexura.app.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import de.mwmrs.nexura.app.testing.Accounts;
import de.mwmrs.nexura.app.testing.Browser;
import de.mwmrs.nexura.app.testing.FakeOpenRouter;
import de.mwmrs.nexura.app.testing.Fixtures;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.content.Visibility;
import de.mwmrs.nexura.core.testing.GarageTestResource;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import de.mwmrs.nexura.core.testing.VipsTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** {@code POST /api/v1/media/{id}/alt-suggestion} and taking a suggestion over (#101, SPEC §11). */
@QuarkusTest
@TestProfile(AltTextApiTest.Configured.class)
@WithTestResource(PostgresTestResource.class)
@WithTestResource(GarageTestResource.class)
@WithTestResource(VipsTestResource.class)
class AltTextApiTest {

    /** OpenRouter configured; the requests go to {@link FakeOpenRouter}. */
    public static class Configured implements QuarkusTestProfile {

        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("nexura.ai.api-key", "sk-or-test", "nexura.ai.model", "google/gemini-2.5-flash",
                    "nexura.ai.min-interval", "PT0.01S");
        }
    }

    private static final String P = "alt-";
    private static final String MEDIA = "/api/v1/media";

    @Inject
    Accounts accounts;

    @Inject
    Fixtures fixtures;

    @Inject
    FakeOpenRouter openRouter;

    private static Map<String, Browser> browsers;
    private static Map<String, Long> ids;

    @BeforeEach
    void signIn() {
        openRouter.reset();
        if (browsers != null) {
            return;
        }
        Map<String, Browser> signedIn = new HashMap<>();
        Map<String, Long> users = new HashMap<>();
        for (var entry : Map.of("admin", Role.ADMIN, "editor", Role.EDITOR, "author", Role.AUTHOR).entrySet()) {
            long id = accounts.create(P + entry.getKey(), entry.getValue(), true);
            users.put(entry.getKey(), id);
            signedIn.put(entry.getKey(), accounts.signedIn(P + entry.getKey(), id));
        }
        browsers = signedIn;
        ids = users;
    }

    @Test
    void meSaysThatAiIsSetUp() {
        ExtractableResponse<Response> me = as("editor").get("/api/v1/auth/me");
        assertTrue(me.jsonPath().getBoolean("ai.key"));
        assertTrue(me.jsonPath().getBoolean("ai.model"));
        assertFalse(me.asString().contains("sk-or-test"));
    }

    @Test
    void onlyAdminsAsk() {
        UUID image = upload("public", null);
        assertEquals(403, suggest("editor", image).statusCode());
        assertEquals(403, suggest("author", image).statusCode());
        assertEquals(404, suggest("admin", UUID.randomUUID()).statusCode());
        assertTrue(openRouter.requests().isEmpty());
    }

    @Test
    void onlyAllowedImagesWithoutAPersonsText() {
        assertProblem(suggest("admin", upload("protected", null)), 409, "urn:nexura:problem:ai-not-allowed");
        UUID pdf = UUID.fromString(as("admin").upload(MEDIA, "a.pdf",
                de.mwmrs.nexura.core.media.Fixtures.uniquePdf(), "visibility", "public").jsonPath().getString("id"));
        assertProblem(suggest("admin", pdf), 409, "urn:nexura:problem:ai-not-allowed");
        assertProblem(suggest("admin", upload("public", "Von Hand")), 409, "urn:nexura:problem:ai-has-alt");
        assertTrue(openRouter.requests().isEmpty());
    }

    @Test
    void theSuggestionCarriesContextButNothingRestricted() {
        UUID image = upload("public", null);
        long members = fixtures.content(ContentType.POST, P + "sommerfest-2026", Visibility.MEMBERS,
                ids.get("editor"), null, false, null);
        fixtures.body(members, """
                {"type":"doc","content":[{"type":"image","attrs":{"mediaId":"%s","caption":"Julian mit Torte"}}]}"""
                .formatted(image));
        fixtures.contentMedia(members, image);
        long secret = fixtures.content(ContentType.POST, P + "geheime-feier", Visibility.RESTRICTED,
                ids.get("editor"), null, false, null);
        fixtures.featuredMedia(secret, image);
        openRouter.answer(FakeOpenRouter.text("Junge mit Geburtstagstorte", "0.0002"));

        ExtractableResponse<Response> answer = suggest("admin", image);
        assertEquals(200, answer.statusCode(), answer.asString());
        assertEquals("Junge mit Geburtstagstorte", answer.jsonPath().getString("alt"));
        // Nothing is saved before the admin takes it over.
        assertEquals(null, as("admin").get(MEDIA + "/" + image).jsonPath().getString("alt"));

        JsonNode request = openRouter.requests().getFirst();
        assertEquals("google/gemini-2.5-flash", request.path("model").asText());
        assertTrue(request.path("provider").path("zdr").asBoolean());
        String context = request.path("messages").path(1).path("content").path(0).path("text").asText();
        assertTrue(context.contains(P + "sommerfest-2026"), context);
        assertTrue(context.contains("Julian mit Torte"), context);
        assertFalse(context.contains("geheime-feier"), context);

        String url = request.path("messages").path(1).path("content").path(1).path("image_url").path("url").asText();
        assertTrue(url.startsWith("data:image/webp;base64,"), url);
        int[] size = webpSize(Base64.getDecoder().decode(url.substring(url.indexOf(',') + 1)));
        assertEquals(1024, Math.max(size[0], size[1]), "the long side is scaled to 1024 px");
    }

    @Test
    void takingTheSuggestionOverUnchangedMarksIt() {
        UUID image = upload("public", null);
        String path = MEDIA + "/" + image;
        String alt = suggest("admin", image).jsonPath().getString("alt");
        ExtractableResponse<Response> saved = as("admin").api("PUT", path,
                Map.of("alt", alt, "visibility", "public", "altAi", true), "\"0\"");
        assertTrue(saved.jsonPath().getBoolean("altAi"), saved.asString());

        // Regenerating is allowed while the text is the AI's.
        assertEquals(200, suggest("admin", image).statusCode());

        // An editor's claim does not count, and changing the text drops the mark.
        ExtractableResponse<Response> edited = as("editor").api("PUT", path,
                Map.of("alt", alt + " am Abend", "visibility", "public", "altAi", true), "\"1\"");
        assertFalse(edited.jsonPath().getBoolean("altAi"));
        assertProblem(suggest("admin", image), 409, "urn:nexura:problem:ai-has-alt");

        // Not for images without AI processing allowed.
        UUID closed = upload("protected", null);
        assertFalse(as("admin").api("PUT", MEDIA + "/" + closed,
                Map.of("alt", "Text", "visibility", "protected", "altAi", true), "\"0\"").jsonPath()
                .getBoolean("altAi"));
    }

    @Test
    void providerErrorsAreReported() {
        UUID image = upload("public", null);
        openRouter.answer(FakeOpenRouter.status(402, null), FakeOpenRouter.status(401, null),
                FakeOpenRouter.status(429, "7"), FakeOpenRouter.status(500, null));
        assertProblem(suggest("admin", image), 502, "urn:nexura:problem:ai-no-credits");
        assertProblem(suggest("admin", image), 502, "urn:nexura:problem:ai-key-invalid");
        ExtractableResponse<Response> limited = suggest("admin", image);
        assertProblem(limited, 503, "urn:nexura:problem:ai-rate-limited");
        assertEquals("7", limited.header("Retry-After"));
        assertProblem(suggest("admin", image), 502, "urn:nexura:problem:ai-failed");
    }

    // Helpers

    private Browser as(String name) {
        return browsers.get(name);
    }

    private ExtractableResponse<Response> suggest(String who, UUID id) {
        return as(who).api("POST", MEDIA + "/" + id + "/alt-suggestion", null, null);
    }

    private UUID upload(String visibility, String alt) {
        byte[] png = de.mwmrs.nexura.core.media.Fixtures.uniquePng(1600, 1200);
        ExtractableResponse<Response> created = alt == null
                ? as("admin").upload(MEDIA, "IMG_1234.png", png, "visibility", visibility)
                : as("admin").upload(MEDIA, "IMG_1234.png", png, "visibility", visibility, "alt", alt);
        assertEquals(201, created.statusCode(), created.asString());
        return UUID.fromString(created.jsonPath().getString("id"));
    }

    private static void assertProblem(ExtractableResponse<Response> response, int status, String type) {
        assertEquals(status, response.statusCode(), response.asString());
        assertEquals(type, response.jsonPath().getString("type"));
    }

    /** Width and height from the header of a lossy, lossless or extended WebP. */
    private static int[] webpSize(byte[] data) {
        String chunk = new String(data, 12, 4, java.nio.charset.StandardCharsets.US_ASCII);
        return switch (chunk) {
            case "VP8 " -> new int[] {(le16(data, 26) & 0x3fff), (le16(data, 28) & 0x3fff)};
            case "VP8L" -> {
                int bits = (data[21] & 0xff) | (data[22] & 0xff) << 8 | (data[23] & 0xff) << 16 | (data[24] & 0xff) << 24;
                yield new int[] {(bits & 0x3fff) + 1, ((bits >> 14) & 0x3fff) + 1};
            }
            case "VP8X" -> new int[] {le24(data, 24) + 1, le24(data, 27) + 1};
            default -> throw new AssertionError("not a WebP: " + chunk);
        };
    }

    private static int le16(byte[] data, int at) {
        return (data[at] & 0xff) | (data[at + 1] & 0xff) << 8;
    }

    private static int le24(byte[] data, int at) {
        return le16(data, at) | (data[at + 2] & 0xff) << 16;
    }
}

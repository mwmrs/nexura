package de.mwmrs.nexura.core.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.mwmrs.nexura.core.ai.OpenRouterProtocol.Failure;
import de.mwmrs.nexura.core.ai.OpenRouterProtocol.Kind;
import de.mwmrs.nexura.core.ai.OpenRouterProtocol.Text;
import de.mwmrs.nexura.core.ai.OpenRouterTransport.Reply;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class OpenRouterProtocolTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void requestUsesTheFixedModelOnlyZeroRetentionEndpointsAndTheImageAsDataUrl() throws Exception {
        JsonNode request = JSON.readTree(OpenRouterProtocol.request("google/gemini-2.5-flash",
                "Verwendet in: Sommerfest", new byte[] {1, 2, 3}));
        assertEquals("google/gemini-2.5-flash", request.path("model").asText());
        assertFalse(request.has("models"), "no routing between models");
        assertTrue(request.path("provider").path("zdr").asBoolean());
        assertEquals("deny", request.path("provider").path("data_collection").asText());
        JsonNode user = request.path("messages").path(1).path("content");
        assertEquals("Kontext:\nVerwendet in: Sommerfest", user.path(0).path("text").asText());
        assertEquals("data:image/webp;base64,AQID", user.path(1).path("image_url").path("url").asText());
        assertTrue(request.path("messages").path(0).path("content").asText().contains("Deutsch")
                || request.path("messages").path(0).path("content").asText().contains("deutschsprachig"));
    }

    @Test
    void readsTextCostAndTokens() {
        Text text = assertInstanceOf(Text.class, OpenRouterProtocol.read(ok("""
                {"choices":[{"message":{"content":"„Bild von einer Torte mit Kerzen“\\n"}}],
                 "usage":{"prompt_tokens":812,"completion_tokens":14,"cost":0.00021}}""")));
        assertEquals("Einer Torte mit Kerzen", text.alt());
        assertEquals(Optional.of(new BigDecimal("0.00021")), text.cost());
        assertEquals(812, text.promptTokens());
        assertEquals(14, text.completionTokens());
    }

    @Test
    void aMissingCostIsUnknownNotFree() {
        Text text = assertInstanceOf(Text.class, OpenRouterProtocol.read(ok("""
                {"choices":[{"message":{"content":"Zwei Kinder am Strand"}}]}""")));
        assertEquals(Optional.empty(), text.cost());
    }

    @Test
    void errorsAreMappedByStatus() {
        assertEquals(Kind.KEY_INVALID, failure(new Reply(401, Optional.empty(), "{}")).kind());
        assertEquals(Kind.NO_CREDITS, failure(new Reply(402, Optional.empty(), "{}")).kind());
        Failure limited = failure(new Reply(429, Optional.of("12"), "{}"));
        assertEquals(Kind.RATE_LIMITED, limited.kind());
        assertEquals(Optional.of(Duration.ofSeconds(12)), limited.retryAfter());
        assertEquals(Optional.empty(), failure(new Reply(429, Optional.of("morgen"), "{}")).retryAfter());
        assertEquals(Kind.FAILED, failure(new Reply(503, Optional.empty(), "")).kind());
        assertEquals(Kind.FAILED, failure(ok("kein json")).kind());
        assertEquals(Kind.FAILED, failure(ok("{\"choices\":[{\"message\":{\"content\":\"  \"}}]}")).kind());
        // Provider errors may come with status 200.
        assertEquals(Kind.NO_CREDITS, failure(ok("{\"error\":{\"code\":402,\"message\":\"x\"}}")).kind());
    }

    @Test
    void errorsKeepOpenRoutersReasonForTheLog() {
        Failure policy = failure(new Reply(404, Optional.empty(),
                "{\"error\":{\"code\":404,\"message\":\"No endpoints found matching your data policy\\n(Zero data retention)\"}}"));
        assertEquals("404: No endpoints found matching your data policy (Zero data retention)", policy.detail());
        assertEquals("503", failure(new Reply(503, Optional.empty(), "<html>")).detail());
        assertEquals("400: ".length() + OpenRouterProtocol.MAX_REASON,
                failure(new Reply(400, Optional.empty(), "{\"error\":{\"message\":\"" + "y".repeat(400) + "\"}}"))
                        .detail().length());
    }

    @Test
    void cleaningKeepsOneShortLine() {
        assertEquals("Foto-Ausstellung im Rathaus", OpenRouterProtocol.clean("\"Foto-Ausstellung im Rathaus\""));
        assertEquals("Hund im Schnee", OpenRouterProtocol.clean("Das Bild zeigt\nhund im Schnee"));
        assertEquals(OpenRouterProtocol.MAX_TEXT, OpenRouterProtocol.clean("x".repeat(900)).length());
        assertEquals("a b", OpenRouterProtocol.clean("a\u0000‮b"));
    }

    @Test
    void contextFindsCaptionsOfImageBlocksWithTheMedium() {
        UUID id = UUID.randomUUID();
        String body = """
                {"type":"doc","content":[
                  {"type":"image","attrs":{"mediaId":"%1$s","caption":"Julian mit Torte"}},
                  {"type":"image","attrs":{"mediaId":"%2$s","caption":"Anderes Bild"}},
                  {"type":"columns","content":[{"type":"column","content":[
                    {"type":"image","attrs":{"mediaId":"%1$s","caption":"18. Geburtstag"}}]}]}
                ]}""".formatted(id, UUID.randomUUID());
        assertEquals(java.util.List.of("Julian mit Torte", "18. Geburtstag"), AltTextContext.captions(body, id));
        assertEquals(java.util.List.of(), AltTextContext.captions("nicht json", id));
    }

    private static Reply ok(String body) {
        return new Reply(200, Optional.empty(), body);
    }

    private static Failure failure(Reply reply) {
        return assertInstanceOf(Failure.class, OpenRouterProtocol.read(reply));
    }
}

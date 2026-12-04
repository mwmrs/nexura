package de.mwmrs.nexura.app.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.core.config.NexuraConfig;
import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfigBuilder;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class WebConfigGuardTest {

    private static final String KEY = "00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff";
    private static final long MAX_BODY = 11 * 1024 * 1024;

    @Test
    void completeConfigurationIsAccepted() {
        assertTrue(WebConfigGuard.check(config(Map.of()), MAX_BODY).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://example.org", "https://example.org/blog", "https://example.org?x=1",
            "https://user@example.org", "example.org", ""})
    void rejectsBaseUrlThatIsNotAnHttpsOrigin(String baseUrl) {
        assertEquals(1, WebConfigGuard.check(config(Map.of("nexura.site.base-url", baseUrl)), MAX_BODY).size());
    }

    @Test
    void requiresSmtp() {
        assertEquals(1, WebConfigGuard.check(config(Map.of("nexura.mail.host", "")), MAX_BODY).size());
    }

    @Test
    void requiresLongEnoughKeys() {
        assertEquals(1, WebConfigGuard.check(config(Map.of("nexura.keys.csrf", "00ff")), MAX_BODY).size());
        assertEquals(1, WebConfigGuard.check(config(Map.of("nexura.keys.totp", "not hex")), MAX_BODY).size());
    }

    @Test
    void requiresS3Keys() {
        assertEquals(1, WebConfigGuard.check(config(Map.of("nexura.media.s3.secret-key", "")), MAX_BODY).size());
    }

    @Test
    void uploadsMustFitIntoTheBodyLimit() {
        assertTrue(WebConfigGuard.check(config(Map.of()), 10 * 1024 * 1024).getFirst().contains("max-body-size"));
        assertEquals(1, WebConfigGuard.check(config(Map.of("nexura.media.max-upload-size", "20000000")), MAX_BODY)
                .size());
    }

    @Test
    void uploadPartsMustFit() {
        // Only the part is too large for this body limit.
        assertTrue(WebConfigGuard.check(config(Map.of("nexura.media.max-upload-size", "1000000")), 5_000_000)
                .getFirst().contains("upload part"));
        assertEquals(1, WebConfigGuard.check(config(Map.of("nexura.media.max-av-size", "90000000000")), MAX_BODY)
                .size());
        assertEquals(1, WebConfigGuard.check(config(Map.of("nexura.media.upload-parts", "0")), MAX_BODY).size());
    }

    /** #101: one fixed model, no OpenRouter routing; without a model the feature is just off. */
    @ParameterizedTest
    @ValueSource(strings = {"openrouter/auto", "~google/gemini-flash-latest", "gemini", "google/", "Google/Gemini"})
    void aiModelMustBeFixed(String model) {
        assertEquals(1, WebConfigGuard.check(config(Map.of("nexura.ai.model", model)), MAX_BODY).size());
    }

    @Test
    void aiNeedsNoModelButAPositiveCostLimit() {
        assertTrue(WebConfigGuard.check(config(Map.of("nexura.ai.model", "google/gemini-2.5-flash",
                "nexura.ai.api-key", "sk-or-v1-x")), MAX_BODY).isEmpty());
        assertTrue(WebConfigGuard.check(config(Map.of("nexura.ai.model", "qwen/qwen2.5-vl-72b-instruct:free")),
                MAX_BODY).isEmpty());
        assertEquals(1, WebConfigGuard.check(config(Map.of("nexura.ai.cost-limit", "0")), MAX_BODY).size());
    }

    private static NexuraConfig config(Map<String, String> overrides) {
        Map<String, String> properties = new HashMap<>(Map.of(
                "nexura.site.base-url", "https://example.org",
                "nexura.mail.host", "smtp.example.org",
                "nexura.mail.from", "site@example.org",
                "nexura.keys.totp", KEY,
                "nexura.keys.ip-hash", KEY,
                "nexura.keys.csrf", KEY,
                "nexura.media.s3.access-key", "GK0011",
                "nexura.media.s3.secret-key", "secret"));
        properties.putAll(overrides);
        return new SmallRyeConfigBuilder()
                .withMapping(NexuraConfig.class)
                .withSources(new PropertiesConfigSource(properties, "test", 100))
                .build()
                .getConfigMapping(NexuraConfig.class);
    }
}

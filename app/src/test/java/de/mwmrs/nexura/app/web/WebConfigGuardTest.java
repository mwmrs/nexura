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

    @Test
    void completeConfigurationIsAccepted() {
        assertTrue(WebConfigGuard.check(config(Map.of())).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://example.org", "https://example.org/blog", "https://example.org?x=1",
            "https://user@example.org", "example.org", ""})
    void rejectsBaseUrlThatIsNotAnHttpsOrigin(String baseUrl) {
        assertEquals(1, WebConfigGuard.check(config(Map.of("nexura.site.base-url", baseUrl))).size());
    }

    @Test
    void requiresSmtp() {
        assertEquals(1, WebConfigGuard.check(config(Map.of("nexura.mail.host", ""))).size());
    }

    @Test
    void requiresLongEnoughKeys() {
        assertEquals(1, WebConfigGuard.check(config(Map.of("nexura.keys.csrf", "00ff"))).size());
        assertEquals(1, WebConfigGuard.check(config(Map.of("nexura.keys.totp", "not hex"))).size());
    }

    private static NexuraConfig config(Map<String, String> overrides) {
        Map<String, String> properties = new HashMap<>(Map.of(
                "nexura.site.base-url", "https://example.org",
                "nexura.mail.host", "smtp.example.org",
                "nexura.mail.from", "site@example.org",
                "nexura.keys.totp", KEY,
                "nexura.keys.ip-hash", KEY,
                "nexura.keys.csrf", KEY));
        properties.putAll(overrides);
        return new SmallRyeConfigBuilder()
                .withMapping(NexuraConfig.class)
                .withSources(new PropertiesConfigSource(properties, "test", 100))
                .build()
                .getConfigMapping(NexuraConfig.class);
    }
}

package de.mwmrs.nexura.core.site;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.core.config.NexuraConfig;
import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfigBuilder;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

class SecurityTxtTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-05T17:45:12Z"), ZoneOffset.UTC);

    private static NexuraConfig.SecurityTxt config(Map<String, String> properties) {
        return new SmallRyeConfigBuilder()
                .withMapping(NexuraConfig.class)
                .withSources(new PropertiesConfigSource(properties, "test", 100))
                .build()
                .getConfigMapping(NexuraConfig.class)
                .securityTxt();
    }

    @Test
    void writesTheFieldsInOrderWithExpiresAtMidnight() {
        Optional<String> file = SecurityTxt.render(config(Map.of(
                "nexura.security-txt.contact", "mailto:security@example.org,https://example.org/kontakt",
                "nexura.security-txt.policy", "https://example.org/policy",
                "nexura.security-txt.preferred-languages", "de,en")),
                "https://example.org/.well-known/security.txt", CLOCK);
        assertEquals("""
                Contact: mailto:security@example.org
                Contact: https://example.org/kontakt
                Expires: 2027-05-04T00:00:00Z
                Policy: https://example.org/policy
                Preferred-Languages: de, en
                Canonical: https://example.org/.well-known/security.txt
                """, file.orElseThrow());
    }

    @Test
    void withoutContactThereIsNoFile() {
        assertEquals(Optional.empty(), SecurityTxt.render(config(Map.of()), "https://example.org/x", CLOCK));
        assertEquals(java.util.List.of(), SecurityTxt.check(config(Map.of())));
    }

    @ParameterizedTest
    @ValueSource(strings = {"security@example.org", "http://example.org/kontakt", "mailto:niemand",
            "javascript:alert(1)", "https://example.org/a b"})
    void rejectsContactsThatAreNoMailtoOrHttpsUri(String contact) {
        assertTrue(SecurityTxt.check(config(Map.of("nexura.security-txt.contact", contact))).size() == 1, contact);
    }

    @Test
    void rejectsPolicyWithoutHttpsAndOddLimits() {
        assertEquals(3, SecurityTxt.check(config(Map.of(
                "nexura.security-txt.policy", "http://example.org/policy",
                "nexura.security-txt.expires-days", "400",
                "nexura.security-txt.preferred-languages", "de; en"))).size());
    }
}

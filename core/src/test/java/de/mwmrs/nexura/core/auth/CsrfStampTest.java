package de.mwmrs.nexura.core.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;

/** Render stamps of forms (SPEC §12): signed, bound to session and purpose, limited in age. */
class CsrfStampTest {

    private static final SecretKeySpec KEY = new SecretKeySpec(new byte[32], "HmacSHA256");
    private static final Instant NOW = Instant.parse("2026-11-06T12:00:00Z");
    private static final Duration MAX = Duration.ofHours(12);

    private final String stamp = CsrfTokens.stamp(KEY, "session", "comments:1", NOW.getEpochSecond());

    @Test
    void reportsTheAgeOfAValidStamp() {
        assertEquals(Optional.of(Duration.ofSeconds(7)), age("session", "comments:1", stamp, NOW.plusSeconds(7)));
        assertEquals(Optional.of(Duration.ZERO), age("session", "comments:1", stamp, NOW.minusSeconds(3)),
                "small clock differences count as zero");
    }

    @Test
    void refusesStampsOfOtherSessionsPurposesOrTimes() {
        assertTrue(age("other", "comments:1", stamp, NOW).isEmpty());
        assertTrue(age("session", "comments:2", stamp, NOW).isEmpty());
        assertTrue(age(null, "comments:1", stamp, NOW).isEmpty());
        assertTrue(age("session", "comments:1", stamp, NOW.minusSeconds(60)).isEmpty(), "from the future");
        assertTrue(age("session", "comments:1", stamp, NOW.plus(MAX).plusSeconds(1)).isEmpty(), "too old");
    }

    @Test
    void refusesForgedStamps() {
        String signature = stamp.substring(stamp.indexOf('.'));
        assertTrue(age("session", "comments:1", (NOW.getEpochSecond() - 600) + signature, NOW).isEmpty());
        assertTrue(age("session", "comments:1", "", NOW).isEmpty());
        assertTrue(age("session", "comments:1", "abc", NOW).isEmpty());
        assertTrue(age("session", "comments:1", "x".repeat(200), NOW).isEmpty());
        assertTrue(age("session", "comments:1", null, NOW).isEmpty());
    }

    private static Optional<Duration> age(String session, String purpose, String stamp, Instant now) {
        return CsrfTokens.stampAge(KEY, session, purpose, stamp, MAX, now);
    }
}

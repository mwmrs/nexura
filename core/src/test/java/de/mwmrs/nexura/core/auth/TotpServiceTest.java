package de.mwmrs.nexura.core.auth;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.core.config.NexuraConfig;
import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfigBuilder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;

class TotpServiceTest {

    /** RFC 6238, appendix B: the SHA-1 secret. */
    private static final byte[] SECRET = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);

    @Test
    void matchesRfc6238TestVectors() {
        // 8-digit values 94287082 and 07081804; the app uses the last six digits.
        assertEquals(OptionalLong.of(1), totpAt(59).verify(SECRET, "287082", null));
        assertEquals(OptionalLong.of(1111111109L / 30), totpAt(1111111109).verify(SECRET, "081804", null));
    }

    @Test
    void acceptsOneStepOfDriftAndRejectsUsedSteps() {
        TotpService totp = totpAt(1111111109);
        long step = 1111111109L / 30;
        String code = totp.currentCode(SECRET);
        assertEquals(OptionalLong.of(step), totp.verify(SECRET, code, step - 1));
        assertTrue(totp.verify(SECRET, code, step).isEmpty(), "replay of the same step");
        assertTrue(totpAt(1111111109 + 30).verify(SECRET, code, null).isPresent(), "one step late");
        assertTrue(totpAt(1111111109 + 60).verify(SECRET, code, null).isEmpty(), "two steps late");
        assertTrue(totp.verify(SECRET, "12345", null).isEmpty());
        assertTrue(totp.verify(SECRET, "abcdef", null).isEmpty());
    }

    @Test
    void otpauthUriHasTheParametersAuthenticatorAppsExpect() {
        String uri = totpAt(0).uri(SECRET, "Mein Verein", "mia");
        assertEquals("otpauth://totp/Mein%20Verein:mia?secret=GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"
                + "&issuer=Mein%20Verein&algorithm=SHA1&digits=6&period=30", uri);
    }

    @Test
    void secretsAreEncryptedAndBoundToTheUser() {
        TotpService totp = totpAt(0);
        byte[] stored = totp.encrypt(SECRET, 42);
        assertArrayEquals(SECRET, totp.decrypt(stored, 42));
        assertThrows(IllegalStateException.class, () -> totp.decrypt(stored, 43));
        stored[stored.length - 1] ^= 1;
        assertThrows(IllegalStateException.class, () -> totp.decrypt(stored, 42));
    }

    private static TotpService totpAt(long epochSecond) {
        NexuraConfig config = new SmallRyeConfigBuilder()
                .withMapping(NexuraConfig.class)
                .withSources(new PropertiesConfigSource(Map.of("nexura.keys.totp", "00".repeat(32)), "test", 100))
                .build()
                .getConfigMapping(NexuraConfig.class);
        return new TotpService(new KeyRing(config), Clock.fixed(Instant.ofEpochSecond(epochSecond), ZoneOffset.UTC));
    }
}

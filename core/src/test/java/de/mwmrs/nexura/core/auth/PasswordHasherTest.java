package de.mwmrs.nexura.core.auth;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.core.config.NexuraConfig;
import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfigBuilder;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PasswordHasherTest {

    private final PasswordHasher hasher = hasher(Map.of("nexura.auth.argon2.memory-kib", "1024",
            "nexura.auth.argon2.iterations", "1"));

    /** RFC 9106, section 5.3 (Argon2id test vector with secret and associated data). */
    @Test
    void matchesRfc9106TestVector() {
        byte[] password = filled(32, 0x01);
        byte[] salt = filled(16, 0x02);
        byte[] secret = filled(8, 0x03);
        byte[] additional = filled(12, 0x04);
        byte[] tag = PasswordHasher.derive(password, salt, new PasswordHasher.Params(32, 3, 4), 32, secret,
                additional);
        assertArrayEquals(HexFormat.of().parseHex(
                "0d640df58d78766c08c037a34a8b53c9d01ef0452d75b65eb52520e96b01e659"), tag);
    }

    @Test
    void verifiesItsOwnHashes() {
        String hash = hasher.hash("korrekt pferd batterie");
        assertTrue(hash.startsWith("$argon2id$v=19$m=1024,t=1,p=1$"));
        assertTrue(hasher.verify("korrekt pferd batterie", hash));
        assertFalse(hasher.verify("korrekt pferd batteri", hash));
        assertNotEquals(hash, hasher.hash("korrekt pferd batterie"), "random salt");
    }

    @Test
    void normalizesUnicode() {
        String composed = "Grüße aus Köln!";
        String decomposed = "Grüße aus Köln!";
        assertTrue(hasher.verify(decomposed, hasher.hash(composed)));
    }

    @Test
    void detectsOutdatedParameters() {
        String hash = hasher.hash("korrekt pferd batterie");
        assertFalse(hasher.needsRehash(hash));
        PasswordHasher stronger = hasher(Map.of("nexura.auth.argon2.memory-kib", "2048",
                "nexura.auth.argon2.iterations", "1"));
        assertTrue(stronger.needsRehash(hash));
        assertTrue(stronger.verify("korrekt pferd batterie", hash), "old hashes keep working");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "",
        "plain",
        "$argon2i$v=19$m=1024,t=1,p=1$c29tZXNhbHRzb21lc2FsdA$AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
        "$argon2id$v=16$m=1024,t=1,p=1$c29tZXNhbHRzb21lc2FsdA$AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
        // memory and iterations far above the bounds: would make verification a DoS
        "$argon2id$v=19$m=9999999,t=1,p=1$c29tZXNhbHRzb21lc2FsdA$AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
        "$argon2id$v=19$m=1024,t=99,p=1$c29tZXNhbHRzb21lc2FsdA$AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
        "$argon2id$v=19$m=1024,t=1,p=0$c29tZXNhbHRzb21lc2FsdA$AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
        "$argon2id$v=19$m=1024,t=1,p=1$c29tZXNhbHRzb21lc2FsdA$AAAA"
    })
    void rejectsMalformedHashes(String phc) {
        assertFalse(hasher.verify("anything", phc));
        assertTrue(hasher.needsRehash(phc));
    }

    private static byte[] filled(int length, int value) {
        byte[] bytes = new byte[length];
        Arrays.fill(bytes, (byte) value);
        return bytes;
    }

    static PasswordHasher hasher(Map<String, String> properties) {
        NexuraConfig config = new SmallRyeConfigBuilder()
                .withMapping(NexuraConfig.class)
                .withSources(new PropertiesConfigSource(properties, "test", 100))
                .build()
                .getConfigMapping(NexuraConfig.class);
        return new PasswordHasher(config);
    }
}

package de.mwmrs.nexura.core.auth;

import jakarta.inject.Singleton;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HexFormat;
import javax.crypto.Mac;

/**
 * IP addresses are only stored as salted hashes (SPEC §2.2): {@code HMAC-SHA256(ip_hash_key,
 * UTC date + "|" + ip)}, truncated to 128 bits. The date rotates the salt daily, without stored
 * state: hashes of the same address are comparable within a day (throttling, audit log), not
 * across days.
 */
@Singleton
public class IpHasher {

    private final KeyRing keys;
    private final Clock clock;

    IpHasher(KeyRing keys, Clock clock) {
        this.keys = keys;
        this.clock = clock;
    }

    public String hash(String ip) {
        if (ip == null || ip.isBlank()) {
            return null;
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(keys.ipHash());
            String day = LocalDate.now(clock.withZone(ZoneOffset.UTC)).toString();
            byte[] digest = mac.doFinal((day + "|" + ip).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 16);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}

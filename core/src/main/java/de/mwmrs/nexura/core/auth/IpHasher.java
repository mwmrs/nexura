package de.mwmrs.nexura.core.auth;

import jakarta.inject.Singleton;
import java.net.InetAddress;
import java.net.UnknownHostException;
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
 * across days. IPv6 addresses count per /64 prefix, the usual allocation to one connection, so
 * that rotating addresses within it does not bypass throttling.
 */
@Singleton
public class IpHasher {

    private final KeyRing keys;
    private final Clock clock;

    IpHasher(KeyRing keys, Clock clock) {
        this.keys = keys;
        this.clock = clock;
    }

    /** IPv4 as is; IPv6 reduced to its /64 prefix. Only IP literals are parsed (no DNS). */
    static String prefix(String ip) {
        if (!ip.contains(":") || !ip.matches("[0-9a-fA-F:.]{2,45}")) {
            return ip;
        }
        try {
            byte[] address = InetAddress.getByName(ip).getAddress();
            if (address.length != 16) {
                return ip;
            }
            return HexFormat.of().formatHex(address, 0, 8) + "::/64";
        } catch (UnknownHostException e) {
            return ip;
        }
    }

    public String hash(String ip) {
        if (ip == null || ip.isBlank()) {
            return null;
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(keys.ipHash());
            String day = LocalDate.now(clock.withZone(ZoneOffset.UTC)).toString();
            byte[] digest = mac.doFinal((day + "|" + prefix(ip)).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 16);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}

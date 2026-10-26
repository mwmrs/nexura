package de.mwmrs.nexura.app.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class ClientAddressTest {

    private final ClientAddress forwarded = new ClientAddress("172.31.250.1, 10.0.0.0/8", "x-forwarded-for");
    private final ClientAddress cloudflare = new ClientAddress("172.31.250.1", "cf-connecting-ip");

    @Test
    void untrustedPeersCannotSpoofTheirAddress() {
        assertEquals("203.0.113.9", forwarded.resolve("203.0.113.9", "198.51.100.1"));
        assertEquals("203.0.113.9", cloudflare.resolve("203.0.113.9", "198.51.100.1"));
    }

    @Test
    void takesTheRightmostUntrustedHop() {
        // The client sent "1.2.3.4" itself; the proxy appended the real address.
        assertEquals("198.51.100.7", forwarded.resolve("172.31.250.1", "1.2.3.4, 198.51.100.7"));
        assertEquals("198.51.100.7", forwarded.resolve("172.31.250.1", "1.2.3.4, 198.51.100.7, 10.1.2.3"));
        assertEquals("172.31.250.1", forwarded.resolve("172.31.250.1", "10.1.2.3"));
        assertEquals("172.31.250.1", forwarded.resolve("172.31.250.1", null));
    }

    @Test
    void ignoresGarbageAndNeverResolvesHostNames() {
        assertEquals("172.31.250.1", forwarded.resolve("172.31.250.1", "example.org"));
        assertEquals("172.31.250.1", forwarded.resolve("172.31.250.1", "1.2.3.4, abc"));
        assertEquals("172.31.250.1", cloudflare.resolve("172.31.250.1", "localhost"));
    }

    @Test
    void readsCloudflareHeaderOnlyFromTrustedProxy() {
        assertEquals("2001:db8::1", cloudflare.resolve("172.31.250.1", "2001:db8::1"));
    }

    @Test
    void rejectsInvalidConfiguration() {
        assertThrows(IllegalArgumentException.class, () -> new ClientAddress("proxy.example.org", "x-forwarded-for"));
        assertThrows(IllegalArgumentException.class, () -> new ClientAddress("127.0.0.1", "x-real-ip"));
    }
}

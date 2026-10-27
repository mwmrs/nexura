package de.mwmrs.nexura.core.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

class IpHasherTest {

    @Test
    void ipv6CountsPerPrefix() {
        assertEquals(IpHasher.prefix("2001:db8:1:2::1"), IpHasher.prefix("2001:db8:1:2:ffff::9"));
        assertNotEquals(IpHasher.prefix("2001:db8:1:2::1"), IpHasher.prefix("2001:db8:1:3::1"));
        assertEquals("203.0.113.7", IpHasher.prefix("203.0.113.7"));
    }
}

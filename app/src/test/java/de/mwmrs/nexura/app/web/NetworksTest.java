package de.mwmrs.nexura.app.web;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class NetworksTest {

    private final Networks networks = Networks.parse(" 10.0.0.0/8, 192.0.2.7,, 2001:db8::/32 ", "test");

    @Test
    void matchesAddressesInsideTheNetworks() {
        assertTrue(networks.contains("10.200.1.2"));
        assertTrue(networks.contains("192.0.2.7"));
        assertTrue(networks.contains("2001:db8:ffff::1"));
        assertFalse(networks.contains("11.0.0.1"));
        assertFalse(networks.contains("192.0.2.8"));
        assertFalse(networks.contains("2001:db9::1"));
    }

    @Test
    void neverMatchesNonAddresses() {
        assertFalse(networks.contains(null));
        assertFalse(networks.contains("localhost"));
        assertFalse(networks.contains("10.0.0.1, 10.0.0.2"));
        // IPv4 and IPv6 are compared only with their own kind.
        assertFalse(Networks.parse("0.0.0.0/0", "test").contains("::1"));
        assertTrue(Networks.parse("0.0.0.0/0", "test").contains("203.0.113.1"));
    }

    @Test
    void emptyListIsEmpty() {
        assertTrue(Networks.parse("", "test").isEmpty());
        assertTrue(Networks.parse(" , ", "test").isEmpty());
        assertFalse(networks.isEmpty());
    }

    @Test
    void rejectsInvalidEntries() {
        assertThrows(IllegalArgumentException.class, () -> Networks.parse("intranet.example.org", "test"));
        assertThrows(IllegalArgumentException.class, () -> Networks.parse("10.0.0.0/", "test"));
        assertThrows(IllegalArgumentException.class, () -> Networks.parse("10.0.0.0/x", "test"));
        assertThrows(IllegalArgumentException.class, () -> Networks.parse("10.0.0.0/33", "test"));
        assertThrows(IllegalArgumentException.class, () -> Networks.parse("2001:db8::/129", "test"));
    }
}

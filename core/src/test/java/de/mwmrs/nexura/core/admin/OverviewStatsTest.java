package de.mwmrs.nexura.core.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class OverviewStatsTest {

    @Test
    void theEndpointIsShownWithoutUserInfoOrPath() {
        assertEquals("http://garage:3900", OverviewStats.endpoint("http://garage:3900"));
        assertEquals("https://s3.example.org", OverviewStats.endpoint("https://key:secret@s3.example.org/x?y#z"));
        assertEquals("?", OverviewStats.endpoint("not a uri"));
        assertEquals("?", OverviewStats.endpoint("garage:3900"));
    }
}

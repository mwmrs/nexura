package de.mwmrs.nexura.app.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RefusalLogTest {

    @Test
    void fixedFormatWithUserId() {
        assertEquals("refused status=403 method=PUT path=/api/v1/users/7 user=42",
                RefusalLog.line("PUT", "/api/v1/users/7", 42L));
        assertEquals("refused status=403 method=POST path=/logout user=-", RefusalLog.line("POST", "/logout", null));
    }

    @Test
    void decodedControlCharactersCannotForgeLogLines() {
        String line = RefusalLog.line("GET", "/api/v1/x\nrefused status=403 user=1\r", null);
        assertTrue(!line.contains("\n") && !line.contains("\r"), line);
        assertTrue(RefusalLog.line("GET", "/" + "a".repeat(500), null).length() < 300);
    }
}

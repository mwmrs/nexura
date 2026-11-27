package de.mwmrs.nexura.core.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;

class RecoveryCodesTest {

    @Test
    void tenDistinctCodesWith120Bits() {
        List<String> codes = RecoveryCodes.generate();
        assertEquals(RecoveryCodes.COUNT, codes.size());
        assertEquals(RecoveryCodes.COUNT, new HashSet<>(codes).size());
        // 24 Base32 characters = 120 bits (ASVS V6.5.2: at least 112 bits without a slow hash).
        codes.forEach(code -> assertTrue(code.matches("([A-Z2-7]{4}-){5}[A-Z2-7]{4}"), code));
    }

    @Test
    void recognizesNewAndOldCodesButNotTotp() {
        String code = RecoveryCodes.generate().getFirst();
        assertTrue(RecoveryCodes.looksLikeCode(code));
        assertTrue(RecoveryCodes.looksLikeCode(code.toLowerCase().replace("-", " ")));
        assertTrue(RecoveryCodes.looksLikeCode("ABCD-EFGH-IJKL-MNOP"));
        assertFalse(RecoveryCodes.looksLikeCode("123456"));
        assertFalse(RecoveryCodes.looksLikeCode("ABCD-EFGH-IJKL-MNOP-QRST"));
        assertFalse(RecoveryCodes.looksLikeCode(null));
    }

    @Test
    void hashIgnoresCaseSpacesAndDashes() {
        String code = RecoveryCodes.generate().getFirst();
        assertEquals(RecoveryCodes.hash(code), RecoveryCodes.hash(code.toLowerCase().replace("-", "  ")));
    }
}

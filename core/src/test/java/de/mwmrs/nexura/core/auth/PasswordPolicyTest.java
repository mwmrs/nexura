package de.mwmrs.nexura.core.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.core.auth.PasswordPolicy.Violation;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class PasswordPolicyTest {

    @Test
    void acceptsLongPasswordsWithoutCompositionRules() {
        assertTrue(PasswordPolicy.check("ein langer satz ohne ziffern").isEmpty());
        assertTrue(PasswordPolicy.check("x".repeat(11) + "y").isEmpty());
    }

    @Test
    void countsCharactersNotBytes() {
        // 12 characters, but more than 12 UTF-16 units and UTF-8 bytes
        assertTrue(PasswordPolicy.check("😀😀😀😀😀😀ääääää").isEmpty());
        assertEquals(Optional.of(Violation.TOO_SHORT), PasswordPolicy.check("😀😀😀😀😀😀ääääa"));
    }

    @Test
    void enforcesLength() {
        assertEquals(Optional.of(Violation.TOO_SHORT), PasswordPolicy.check("elf zeichen"));
        assertEquals(Optional.of(Violation.TOO_LONG), PasswordPolicy.check("a".repeat(129)));
        assertTrue(PasswordPolicy.check("ab".repeat(64)).isEmpty());
    }

    @Test
    void rejectsCommonPasswordsCaseInsensitively() {
        assertEquals(Optional.of(Violation.COMMON), PasswordPolicy.check("123456789012"));
        assertEquals(Optional.of(Violation.COMMON), PasswordPolicy.check("QAZWSXEDCRFV"));
    }

    @Test
    void rejectsAccountData() {
        assertEquals(Optional.of(Violation.PERSONAL),
                PasswordPolicy.check("Mia.Mitglied2024", "mia.mitglied", "mia@example.test"));
        assertEquals(Optional.of(Violation.PERSONAL),
                PasswordPolicy.check("meine-vereinsseite", "mia", "mia@example.test", "Meine Vereinsseite"));
        assertTrue(PasswordPolicy.check("mia mag lange passwörter", "mia", "mia@example.test").isEmpty());
    }
}

package de.mwmrs.nexura.core.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class LegacyPasswordsTest {

    /**
     * Computed by WordPress' own code with core/src/test/php/wp-password-vectors.sh (WordPress 7.1.4,
     * PHP 8.4); the last column is what wp_check_password answers. Passwords are invented.
     */
    static Stream<Arguments> wordpressVectors() {
        return Stream.of(
            Arguments.of("wp_bcrypt", "korrekt Pferd Batterie", "$wp$2y$05$So48OA9x6XfcaJ35x5B6m.oBwZREYaqIw0wtaC/oUDIsvagW.SmMu", true),
            Arguments.of("wp_phpass", "korrekt Pferd Batterie", "$P$BtVqxqaALUJgGjLY0lRhu9yuucOdWV/", true),
            Arguments.of("wp_bcrypt", "korrekt Pferd Batterie", "$2y$05$bfGfu4DrL8LAep8J09VK9.KtY6ywyFqhTCOP0oK/APkO8mLeBIfiO", true),
            Arguments.of("wp_bcrypt", "Grüße aus Köln ß€", "$wp$2y$05$vv14fa.Nirq4wqZYfl.6xeDnAvH0cIM7tsDzKX4DPDFzTiOEo59tm", true),
            Arguments.of("wp_phpass", "Grüße aus Köln ß€", "$P$BprP7b3Neba6cAxB/FoIi/Axms.RFu0", true),
            Arguments.of("wp_bcrypt", "Grüße aus Köln ß€", "$2y$05$1VYznRSNLKQxajNa/TlCe./GdcihM3Ce0Rq5ge6iVLQMqYLm10fB2", true),
            Arguments.of("wp_bcrypt", "Lange Passphrase ohne Ende Lange Passphrase ohne Ende Lange Passphrase ohne Ende Lange Passphrase ohne Ende", "$wp$2y$05$8Oe.z1mHy3mpMaMybr36AOBOX.AbVEaIKJti.13e8P4HtKYtjYgu6", true),
            Arguments.of("wp_phpass", "Lange Passphrase ohne Ende Lange Passphrase ohne Ende Lange Passphrase ohne Ende Lange Passphrase ohne Ende", "$P$BUiVADcuo4Hg1.9Z94svYKY.2ILnoP/", true),
            Arguments.of("wp_bcrypt", "Lange Passphrase ohne Ende Lange Passphrase ohne Ende Lange Passphrase ohne Ende Lange Passphrase ohne Ende", "$2y$05$qMw4gNJxZhVVMa.xPx7EO.H6Cnue6c9GkDvjExLFZti1IQQBtEnja", true),
            Arguments.of("wp_phpass", "phpBB-Benutzer", "$H$6EYL.05NQ3P3Rm4uFiO/kncPqdeVY40", true),
            Arguments.of("wp_md5", "altes Passwort", "bbde52ddfc21d0fc2d808b6fa226d86c", true),
            Arguments.of("wp_bcrypt", " leer ", "$wp$2y$05$.nKucn.Gq01qr9LMZgdJPujQW.LhjAu5mMNyWniymH4uRNND8Fpae", false),
            Arguments.of("wp_bcrypt", "leer", "$wp$2y$05$.nKucn.Gq01qr9LMZgdJPujQW.LhjAu5mMNyWniymH4uRNND8Fpae", true));
    }

    @ParameterizedTest
    @MethodSource("wordpressVectors")
    void answersLikeWordPress(String scheme, String password, String hash, boolean expected) {
        assertEquals(expected, LegacyPasswords.verify(scheme, password, hash));
        assertFalse(LegacyPasswords.verify(scheme, "x" + password, hash));
    }

    @Test
    void prehashKeepsBytesBeyond72() {
        String hash = "$wp$2y$05$8Oe.z1mHy3mpMaMybr36AOBOX.AbVEaIKJti.13e8P4HtKYtjYgu6";
        String password = "Lange Passphrase ohne Ende Lange Passphrase ohne Ende Lange Passphrase ohne Ende Lange "
                + "Passphrase ohne Ende";
        assertTrue(LegacyPasswords.verify("wp_bcrypt", password, hash));
        assertFalse(LegacyPasswords.verify("wp_bcrypt", password.substring(0, 80), hash));
    }

    @Test
    void plainBcryptUsesTheFirst72BytesLikePhp() {
        String hash = "$2y$05$qMw4gNJxZhVVMa.xPx7EO.H6Cnue6c9GkDvjExLFZti1IQQBtEnja";
        String password = "Lange Passphrase ohne Ende Lange Passphrase ohne Ende Lange Passphrase ohne Ende Lange "
                + "Passphrase ohne Ende";
        assertTrue(LegacyPasswords.verify("wp_bcrypt", password.substring(0, 72) + " anderes Ende", hash));
    }

    @Test
    void encode64MatchesPhpass() {
        // crypt_private() output for the phpBB vector: setting (12 characters) + encode64(md5, 16).
        assertEquals(22, LegacyPasswords.encode64(new byte[16], 16).length());
        assertEquals("..........", LegacyPasswords.encode64(new byte[7], 7));
    }

    @Test
    void rejectsMalformedAndOutOfBoundsHashes() {
        String phpass = "$P$BYJek60KDunGnV4H1m1wJBkqinmswo0";
        String password = "korrekt Pferd Batterie";
        // Same hash with 2^30 rounds: WordPress would accept the setting, Nexura caps it.
        assertFalse(LegacyPasswords.verify("wp_phpass", password, "$P$S" + phpass.substring(4)));
        assertFalse(LegacyPasswords.verify("wp_phpass", password, phpass.substring(0, 33)));
        assertFalse(LegacyPasswords.verify("wp_phpass", password, "$X$" + phpass.substring(3)));
        assertFalse(LegacyPasswords.verify("wp_bcrypt", password,
                "$2y$31$hI1iHV15rrTAmEd4j3gmteebisESjG4k9TQPqrQB2AD0iUAbmEQQG"));
        assertFalse(LegacyPasswords.verify("wp_bcrypt", password, "$2y$05$garbage"));
        assertFalse(LegacyPasswords.verify("wp_bcrypt", password, "$wp"));
        assertFalse(LegacyPasswords.verify("wp_md5", "altes Passwort", "BBDE52DDFC21D0FC2D808B6FA226D86C"));
        assertFalse(LegacyPasswords.verify("wp_md5", "", ""));
        // A hash only matches under its own scheme.
        assertFalse(LegacyPasswords.verify("wp_md5", password, phpass));
        assertFalse(LegacyPasswords.verify("argon2id", password, phpass));
        assertFalse(LegacyPasswords.verify("wp_phpass", null, phpass));
        assertFalse(LegacyPasswords.verify("wp_phpass", "x".repeat(4097), phpass));
    }

    @ParameterizedTest
    @MethodSource("wordpressVectors")
    void recognizesTheSchemeOfEveryVector(String scheme, String password, String hash, boolean matches) {
        assertEquals(scheme, LegacyPasswords.schemeOf(hash));
        assertEquals(scheme, PasswordHasher.legacySchemeOf(hash).orElseThrow());
    }

    @Test
    void recognizesUnsaltedMd5AndRejectsEverythingElse() {
        assertEquals("wp_md5", LegacyPasswords.schemeOf("5f4dcc3b5aa765d61d8327deb882cf99"));
        assertEquals(null, LegacyPasswords.schemeOf("5F4DCC3B5AA765D61D8327DEB882CF99"));
        assertEquals(null, LegacyPasswords.schemeOf(""));
        assertEquals(null, LegacyPasswords.schemeOf(null));
        assertEquals(null, LegacyPasswords.schemeOf("$argon2id$v=19$m=19456,t=2,p=1$c2FsdHNhbHQ$aGFzaGhhc2hoYXNoaGFzaA"));
        assertEquals(null, LegacyPasswords.schemeOf("$P$tooshort"));
        assertEquals(null, LegacyPasswords.schemeOf("$wp$P$BtVqxqaALUJgGjLY0lRhu9yuucOdWV/"));
        assertTrue(PasswordHasher.legacySchemeOf("plain text password").isEmpty());
    }
}

package de.mwmrs.nexura.core.auth;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Recovery codes (SPEC §13.2): ten per setup, 80 random bits each, shown once as
 * {@code XXXX-XXXX-XXXX-XXXX} (Base32) and stored only as SHA-256. With 80 bits of randomness a
 * salt or slow hash adds nothing.
 */
public final class RecoveryCodes {

    public static final int COUNT = 10;

    private RecoveryCodes() {
    }

    public static List<String> generate() {
        List<String> codes = new ArrayList<>(COUNT);
        for (int i = 0; i < COUNT; i++) {
            String raw = Base32.encode(Tokens.randomBytes(10));
            codes.add(String.join("-", raw.substring(0, 4), raw.substring(4, 8), raw.substring(8, 12),
                    raw.substring(12, 16)));
        }
        return codes;
    }

    /** Hash of the code as typed: case, spaces and dashes do not matter. */
    public static String hash(String code) {
        return Tokens.hash(normalize(code));
    }

    /** True if the input looks like a recovery code rather than a TOTP code. */
    public static boolean looksLikeCode(String input) {
        return input != null && normalize(input).matches("[A-Z2-7]{16}");
    }

    private static String normalize(String code) {
        return code.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
    }
}

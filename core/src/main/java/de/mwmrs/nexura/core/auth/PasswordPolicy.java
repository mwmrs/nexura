package de.mwmrs.nexura.core.auth;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.HashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Password rules after NIST SP 800-63B (SPEC §13.1): 12 to 128 characters, no composition
 * rules, not on the list of common passwords, and not built from the account's own name.
 */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 12;
    public static final int MAX_LENGTH = 128;
    private static final String LIST = "/nexura/auth/common-passwords.txt";

    public enum Violation {
        TOO_SHORT("Das Passwort muss mindestens " + MIN_LENGTH + " Zeichen lang sein."),
        TOO_LONG("Das Passwort darf höchstens " + MAX_LENGTH + " Zeichen lang sein."),
        COMMON("Dieses Passwort ist zu verbreitet und kann nicht verwendet werden."),
        PERSONAL("Das Passwort darf nicht aus Benutzername, E-Mail-Adresse oder dem Namen der Website bestehen.");

        private final String message;

        Violation(String message) {
            this.message = message;
        }

        /** Message for the user (German UI). */
        public String message() {
            return message;
        }
    }

    private PasswordPolicy() {
    }

    /**
     * Checks a new password.
     *
     * @param context words the password must not consist of: username, e-mail, site title …
     */
    public static Optional<Violation> check(String password, String... context) {
        String normalized = Normalizer.normalize(password, Normalizer.Form.NFC);
        int length = normalized.codePointCount(0, normalized.length());
        if (length < MIN_LENGTH) {
            return Optional.of(Violation.TOO_SHORT);
        }
        if (length > MAX_LENGTH) {
            return Optional.of(Violation.TOO_LONG);
        }
        String lower = normalized.toLowerCase(Locale.ROOT);
        if (Common.WORDS.contains(lower)) {
            return Optional.of(Violation.COMMON);
        }
        String letters = lower.replaceAll("[^\\p{L}\\p{N}]", "");
        boolean personal = Stream.of(context)
                .filter(w -> w != null)
                .flatMap(w -> Stream.of(w.toLowerCase(Locale.ROOT), w.toLowerCase(Locale.ROOT).split("@")[0]))
                .map(w -> w.replaceAll("[^\\p{L}\\p{N}]", ""))
                .filter(w -> w.length() >= 4)
                .anyMatch(w -> letters.equals(w) || letters.replaceAll("[0-9]+$", "").equals(w));
        return personal ? Optional.of(Violation.PERSONAL) : Optional.empty();
    }

    /** Loaded on first use. */
    private static final class Common {

        static final Set<String> WORDS = load();

        private static Set<String> load() {
            try (InputStream in = PasswordPolicy.class.getResourceAsStream(LIST)) {
                if (in == null) {
                    throw new IllegalStateException(LIST + " is missing");
                }
                Set<String> words = new HashSet<>(64_000);
                BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
                for (String line; (line = reader.readLine()) != null; ) {
                    if (!line.isEmpty()) {
                        words.add(line);
                    }
                }
                return Set.copyOf(words);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }
}

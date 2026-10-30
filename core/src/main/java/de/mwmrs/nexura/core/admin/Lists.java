package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.editing.InvalidInputException;
import de.mwmrs.nexura.core.editing.Violation;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Paging and search helpers shared by the admin lists (SPEC §14). */
final class Lists {

    static final int MAX_SIZE = 100;

    private Lists() {
    }

    /** {@code page} starts at 1; {@code size} is capped at {@value #MAX_SIZE}. */
    static void checkPage(int page, int size) {
        List<Violation> violations = new ArrayList<>();
        if (page < 1) {
            violations.add(new Violation("page", "must be at least 1"));
        }
        if (size < 1 || size > MAX_SIZE) {
            violations.add(new Violation("size", "must be between 1 and " + MAX_SIZE));
        }
        throwIfAny(violations);
    }

    /** A case-insensitive {@code like} pattern with {@code escape '\'}; null for an empty search. */
    static String likePattern(String search) {
        if (search == null || search.isBlank()) {
            return null;
        }
        String text = search.strip().toLowerCase(Locale.ROOT);
        return "%" + text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    static void throwIfAny(List<Violation> violations) {
        if (!violations.isEmpty()) {
            throw new InvalidInputException(violations);
        }
    }
}

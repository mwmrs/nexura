package de.mwmrs.nexura.core.render;

import java.util.Locale;
import java.util.Optional;

/** Block width (SPEC §7.1); rendered as {@code nx-align-*}. */
public enum Align {
    CONTENT,
    WIDE,
    FULL;

    public String cssClass() {
        return "nx-align-" + name().toLowerCase(Locale.ROOT);
    }

    public static Optional<Align> parse(String value) {
        for (Align align : values()) {
            if (align.name().toLowerCase(Locale.ROOT).equals(value)) {
                return Optional.of(align);
            }
        }
        return Optional.empty();
    }
}

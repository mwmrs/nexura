package de.mwmrs.nexura.core.widget;

import de.mwmrs.nexura.core.access.Viewer;
import java.util.Locale;
import java.util.Optional;

/** Display condition of a widget instance (SPEC §10.6). */
public enum Display {
    ALL,
    GUESTS,
    MEMBERS;

    public boolean appliesTo(Viewer viewer) {
        return switch (this) {
            case ALL -> true;
            case GUESTS -> !viewer.isAuthenticated();
            case MEMBERS -> viewer.isAuthenticated();
        };
    }

    public static Optional<Display> parse(String value) {
        for (Display display : values()) {
            if (display.name().toLowerCase(Locale.ROOT).equals(value)) {
                return Optional.of(display);
            }
        }
        return Optional.empty();
    }
}

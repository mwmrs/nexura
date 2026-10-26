package de.mwmrs.nexura.core.theme;

import java.util.List;

/** A theme cannot be used; the message lists every problem found. */
public class ThemeException extends RuntimeException {

    public ThemeException(String theme, List<String> errors) {
        super("Theme " + theme + " is invalid: " + String.join("; ", errors));
    }
}

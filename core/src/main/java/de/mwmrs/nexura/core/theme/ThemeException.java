package de.mwmrs.nexura.core.theme;

import java.util.List;

/** A theme cannot be used; the message lists every problem found. */
public class ThemeException extends RuntimeException {

    private final transient List<String> errors;

    public ThemeException(String theme, List<String> errors) {
        super("Theme " + theme + " is invalid: " + String.join("; ", errors));
        this.errors = List.copyOf(errors);
    }

    /** The problems, e.g. {@code templates/index.html is missing}. */
    public List<String> errors() {
        return errors;
    }
}

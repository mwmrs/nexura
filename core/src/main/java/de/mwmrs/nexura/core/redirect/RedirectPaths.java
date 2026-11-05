package de.mwmrs.nexura.core.redirect;

import java.util.Locale;
import java.util.regex.Pattern;

/** The one form in which redirect sources are stored and looked up. */
public final class RedirectPaths {

    private static final Pattern ESCAPE = Pattern.compile("%[0-9a-fA-F]{2}");

    private RedirectPaths() {
    }

    /** Upper-case percent escapes, so that {@code /%c3%bc} and {@code /%C3%BC} are the same path. */
    public static String normalize(String path) {
        return ESCAPE.matcher(path).replaceAll(match -> match.group().toUpperCase(Locale.ROOT));
    }
}

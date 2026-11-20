package de.mwmrs.nexura.core.redirect;

import java.util.Locale;
import java.util.regex.Pattern;

/** The one form in which redirect sources are stored and looked up. */
public final class RedirectPaths {

    private static final Pattern ESCAPE = Pattern.compile("%[0-9a-fA-F]{2}");
    private static final Pattern SOURCE = Pattern.compile("^/[\\x21-\\x7e]+$");
    public static final int MAX_PATH = 2048;

    private RedirectPaths() {
    }

    /** Upper-case percent escapes, so that {@code /%c3%bc} and {@code /%C3%BC} are the same path. */
    public static String normalize(String path) {
        return ESCAPE.matcher(path).replaceAll(match -> match.group().toUpperCase(Locale.ROOT));
    }

    /**
     * Whether the path can be a redirect source as {@code RedirectFilter} compares it: absolute,
     * without trailing slash, query or fragment, in ASCII (other characters as {@code %XX}), without
     * dot segments. System paths ({@code ReservedPaths}) are the caller's check.
     */
    public static boolean isValidSource(String path) {
        return path != null && path.length() <= MAX_PATH && SOURCE.matcher(path).matches() && !path.endsWith("/")
                && !path.contains("//") && !path.contains("\\") && !path.contains("?") && !path.contains("#")
                && !path.contains("/./") && !path.contains("/../") && !path.endsWith("/.") && !path.endsWith("/..");
    }
}

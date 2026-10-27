package de.mwmrs.nexura.core.site;

import java.util.regex.Pattern;

/**
 * Targets for {@code ?next=} after login and re-authentication: only absolute paths of this site,
 * never another host (no open redirect). Everything else becomes {@code /}.
 */
public final class SafeRedirect {

    private static final Pattern SAFE = Pattern.compile("^/(?![/\\\\])[\\x21-\\x7e]*$");
    private static final int MAX_LENGTH = 2048;

    private SafeRedirect() {
    }

    public static String of(String next) {
        if (next == null || next.length() > MAX_LENGTH || !SAFE.matcher(next).matches() || next.contains("\\")
                || next.contains("/../") || next.endsWith("/..")) {
            return "/";
        }
        return next;
    }
}

package de.mwmrs.nexura.app.auth;

import jakarta.ws.rs.core.NewCookie;

/**
 * Cookie attributes of SPEC §13.3: {@code __Host-} prefix (no {@code Domain}, {@code Path=/},
 * {@code Secure}), {@code HttpOnly}, {@code SameSite=Strict}. Without {@code Max-Age} they end
 * with the browser session; the server enforces the timeouts.
 */
public final class SessionCookies {

    /** The session token. */
    public static final String SESSION = "__Host-nexura-session";

    /** Random value that binds CSRF tokens of forms before login (double submit). */
    public static final String PRE_SESSION = "__Host-nexura-pre";

    /** Invitation or reset token after it was moved out of the URL. */
    public static final String TOKEN = "__Host-nexura-token";

    private SessionCookies() {
    }

    public static NewCookie set(String name, String value) {
        return new NewCookie.Builder(name)
                .value(value)
                .path("/")
                .secure(true)
                .httpOnly(true)
                .sameSite(NewCookie.SameSite.STRICT)
                .build();
    }

    public static NewCookie clear(String name) {
        return new NewCookie.Builder(name)
                .value("")
                .path("/")
                .secure(true)
                .httpOnly(true)
                .sameSite(NewCookie.SameSite.STRICT)
                .maxAge(0)
                .build();
    }
}

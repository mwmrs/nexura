package de.mwmrs.nexura.app.auth;

import jakarta.ws.rs.core.NewCookie;
import java.time.Duration;

/**
 * Cookie attributes of SPEC §13.3: {@code __Host-} prefix (no {@code Domain}, {@code Path=/},
 * {@code Secure}), {@code HttpOnly}, {@code SameSite=Strict} (except {@link #TOKEN}). Without
 * {@code Max-Age} they end with the browser session; the server enforces the timeouts.
 */
public final class SessionCookies {

    /**
     * Sent when a session ends (ASVS V14.3.1): the browser drops cached pages of the session. Site
     * and admin keep no session data in browser storage, and the cookie is cleared separately.
     */
    public static final String CLEAR_SITE_DATA = "\"cache\"";


    /** The session token. */
    public static final String SESSION = "__Host-nexura-session";

    /**
     * A trusted device (SPEC §13.2): skips the second factor at login. Unlike the session it
     * survives the end of the browser session ({@code Max-Age} as long as the trust); logging out
     * keeps it.
     */
    public static final String DEVICE = "__Host-nexura-device";

    /** Random value that binds CSRF tokens of forms before login (double submit). */
    public static final String PRE_SESSION = "__Host-nexura-pre";

    /**
     * Invitation or reset token after it was moved out of the URL. {@code SameSite=Lax}, unlike
     * the others: the link is opened from a webmail (another site), and browsers withhold Strict
     * cookies on such a navigation and its redirects. Forms using it are still protected by the
     * Strict pre-session token and the origin check.
     */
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

    /** The trusted device cookie ({@link #DEVICE}): {@code SameSite=Strict}, lives as long as the trust. */
    public static NewCookie device(String value, Duration validity) {
        return new NewCookie.Builder(DEVICE)
                .value(value)
                .path("/")
                .secure(true)
                .httpOnly(true)
                .sameSite(NewCookie.SameSite.STRICT)
                .maxAge((int) Math.min(Integer.MAX_VALUE, validity.toSeconds()))
                .build();
    }

    /** The token cookie ({@link #TOKEN}): {@code SameSite=Lax}, lives as long as the token. */
    public static NewCookie token(String value, Duration validity) {
        return new NewCookie.Builder(TOKEN)
                .value(value)
                .path("/")
                .secure(true)
                .httpOnly(true)
                .sameSite(NewCookie.SameSite.LAX)
                .maxAge((int) validity.toSeconds())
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

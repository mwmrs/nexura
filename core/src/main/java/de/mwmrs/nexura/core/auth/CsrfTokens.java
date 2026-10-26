package de.mwmrs.nexura.core.auth;

import jakarta.inject.Singleton;

/**
 * CSRF tokens (SPEC §13.3), in addition to {@code SameSite=Strict} and the origin check. A token
 * is an HMAC bound either to the session or, before login, to a random pre-session cookie
 * (double submit). No state is stored.
 */
@Singleton
public class CsrfTokens {

    private final KeyRing keys;

    CsrfTokens(KeyRing keys) {
        this.keys = keys;
    }

    public String forSession(String sessionIdHash) {
        return Tokens.hmac(keys.csrf(), "session|" + sessionIdHash);
    }

    public String forPreSession(String preSessionCookie) {
        return Tokens.hmac(keys.csrf(), "pre|" + preSessionCookie);
    }

    public boolean validForSession(String sessionIdHash, String token) {
        return sessionIdHash != null && Tokens.same(forSession(sessionIdHash), token);
    }

    public boolean validForPreSession(String preSessionCookie, String token) {
        return Tokens.wellFormed(preSessionCookie) && Tokens.same(forPreSession(preSessionCookie), token);
    }
}

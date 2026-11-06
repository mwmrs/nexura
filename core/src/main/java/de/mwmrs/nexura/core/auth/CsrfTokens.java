package de.mwmrs.nexura.core.auth;

import jakarta.inject.Singleton;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import javax.crypto.SecretKey;

/**
 * CSRF tokens (SPEC §13.3), in addition to {@code SameSite=Strict} and the origin check. A token
 * is an HMAC bound either to the session or, before login, to a random pre-session cookie
 * (double submit). No state is stored.
 *
 * <p>Also issues render stamps for forms of the site (SPEC §12): the time a form was rendered,
 * signed and bound to session and purpose, so that a minimum time before sending can be enforced.
 */
@Singleton
public class CsrfTokens {

    /** Tolerated clock difference for stamps from the future (several instances, clock steps). */
    static final Duration SKEW = Duration.ofSeconds(5);

    private final KeyRing keys;
    private final Clock clock;

    CsrfTokens(KeyRing keys, Clock clock) {
        this.keys = keys;
        this.clock = clock;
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

    /** A stamp of the current time for a form with this purpose, e.g. {@code comments:42}. */
    public String stamp(String sessionIdHash, String purpose) {
        return stamp(keys.csrf(), sessionIdHash, purpose, clock.instant().getEpochSecond());
    }

    /** The age of a stamp; empty if it is forged, of another session or purpose, future or too old. */
    public Optional<Duration> stampAge(String sessionIdHash, String purpose, String stamp, Duration maxAge) {
        return stampAge(keys.csrf(), sessionIdHash, purpose, stamp, maxAge, clock.instant());
    }

    static String stamp(SecretKey key, String sessionIdHash, String purpose, long epochSecond) {
        return epochSecond + "." + Tokens.hmac(key, "stamp|" + sessionIdHash + "|" + purpose + "|" + epochSecond);
    }

    static Optional<Duration> stampAge(SecretKey key, String sessionIdHash, String purpose, String stamp,
            Duration maxAge, Instant now) {
        if (sessionIdHash == null || purpose == null || stamp == null || stamp.length() > 128) {
            return Optional.empty();
        }
        int dot = stamp.indexOf('.');
        long epoch;
        try {
            epoch = Long.parseLong(stamp.substring(0, Math.max(dot, 0)));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
        if (!Tokens.same(stamp(key, sessionIdHash, purpose, epoch), stamp)) {
            return Optional.empty();
        }
        Duration age = Duration.between(Instant.ofEpochSecond(epoch), now);
        if (age.compareTo(SKEW.negated()) < 0 || age.compareTo(maxAge) > 0) {
            return Optional.empty();
        }
        return Optional.of(age.isNegative() ? Duration.ZERO : age);
    }
}

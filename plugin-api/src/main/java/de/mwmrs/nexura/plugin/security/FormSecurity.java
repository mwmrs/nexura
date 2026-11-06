package de.mwmrs.nexura.plugin.security;

import java.time.Duration;
import java.util.Optional;

/**
 * Building blocks for forms of the public site (SPEC §12). Forms with a token are only rendered
 * for signed-in visitors, whose pages are never cached.
 */
public interface FormSecurity {

    /** The value for the hidden field {@value FormPost#FIELD}; null without a complete session. */
    String csrfToken();

    /**
     * An opaque, signed record of the current time, bound to the session and the purpose (e.g.
     * {@code comments:42}); null without a complete session. Put it in the form to require a
     * minimum time between rendering and sending.
     */
    String issueStamp(String purpose);

    /**
     * How long ago {@link #issueStamp} was called for this stamp. Empty if it is forged, belongs
     * to another session or purpose, lies in the future, or is older than {@code maxAge}.
     */
    Optional<Duration> stampAge(String purpose, String stamp, Duration maxAge);
}

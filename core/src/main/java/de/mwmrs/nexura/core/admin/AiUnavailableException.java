package de.mwmrs.nexura.core.admin;

import java.util.Locale;

/** The AI may not describe this medium (#101); answered with 409 and the reason as problem type. */
public class AiUnavailableException extends RuntimeException {

    public enum Reason {
        /** No API key or no valid model. */
        NOT_CONFIGURED,
        /** Not an image, or AI processing is not allowed for it. */
        NOT_ALLOWED,
        /** A person wrote the alt text; it is never replaced. */
        HAS_ALT;

        /** {@code not-configured} etc., the end of the problem type. */
        public String code() {
            return name().toLowerCase(Locale.ROOT).replace('_', '-');
        }
    }

    private final Reason reason;

    public AiUnavailableException(Reason reason) {
        super("AI unavailable: " + reason);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}

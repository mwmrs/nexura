package de.mwmrs.nexura.core.media;

/** An upload that is not accepted (SPEC §11); answered with 422 for the field {@code file}. */
public class UnusableFileException extends RuntimeException {

    public enum Reason {
        /** None of the accepted types ({@link MediaFormat}) by its signature. */
        UNSUPPORTED_TYPE,
        /** Larger than {@code nexura.media.max-upload-size}. */
        TOO_LARGE,
        /** More pixels than allowed, checked before decoding. */
        TOO_MANY_PIXELS,
        /** Truncated, malformed, or its content does not match the signature. */
        DAMAGED
    }

    private final Reason reason;

    public UnusableFileException(Reason reason) {
        super("Unusable file: " + reason);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}

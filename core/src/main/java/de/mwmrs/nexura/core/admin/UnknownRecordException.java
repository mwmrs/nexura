package de.mwmrs.nexura.core.admin;

/** The term, user or group does not exist; answered with 404 at the API. */
public class UnknownRecordException extends RuntimeException {

    public UnknownRecordException(String kind) {
        super("Unknown " + kind);
    }
}

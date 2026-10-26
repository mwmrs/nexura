package de.mwmrs.nexura.core.auth;

/** A sensitive action needs a fresh re-authentication first (SPEC §13.3). */
public class ReauthRequiredException extends RuntimeException {

    public ReauthRequiredException() {
        super("re-authentication required", null, false, false);
    }
}

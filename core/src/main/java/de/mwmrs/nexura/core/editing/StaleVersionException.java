package de.mwmrs.nexura.core.editing;

/** The client edited an outdated version (SPEC §5.4); answered with 409. */
public class StaleVersionException extends RuntimeException {

    public StaleVersionException() {
        super("Stale version", null, false, false);
    }
}

package de.mwmrs.nexura.core.admin;

/** A medium that content still refers to cannot be deleted (SPEC §5.4); answered with 409. */
public class MediaInUseException extends RuntimeException {

    public MediaInUseException() {
        super("Medium is in use");
    }
}

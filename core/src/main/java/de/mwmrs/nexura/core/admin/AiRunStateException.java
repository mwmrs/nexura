package de.mwmrs.nexura.core.admin;

/**
 * A run cannot be started, paused, resumed or cancelled in its current state (#101), e.g. a second
 * run while one is open; answered with 409.
 */
public class AiRunStateException extends RuntimeException {

    public AiRunStateException(String message) {
        super(message);
    }
}

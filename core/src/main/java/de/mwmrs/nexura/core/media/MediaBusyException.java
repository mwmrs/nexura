package de.mwmrs.nexura.core.media;

/** All image workers stayed busy for the whole timeout; answered with 503. */
public class MediaBusyException extends RuntimeException {

    public MediaBusyException() {
        super("Image processing is busy");
    }
}

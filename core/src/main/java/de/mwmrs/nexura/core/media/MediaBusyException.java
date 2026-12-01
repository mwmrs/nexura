package de.mwmrs.nexura.core.media;

/** Image workers, upload parts or the upload itself stayed busy; answered with 503. */
public class MediaBusyException extends RuntimeException {

    public MediaBusyException() {
        super("Media processing is busy");
    }
}

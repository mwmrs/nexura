package de.mwmrs.nexura.importer.wp;

/** Invalid or unsupported serialized PHP data. */
public class PhpFormatException extends RuntimeException {

    public PhpFormatException(String message) {
        super(message);
    }
}

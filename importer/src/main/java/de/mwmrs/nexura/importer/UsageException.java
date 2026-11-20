package de.mwmrs.nexura.importer;

/** Invalid command line; the importer exits with code 2 and prints the usage. */
public class UsageException extends Exception {

    public UsageException(String message) {
        super(message);
    }
}

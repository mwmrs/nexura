package de.mwmrs.nexura.core.admin;

/** The user has used up the upload rate limit (SPEC §2); answered with 429. */
public class UploadLimitException extends RuntimeException {

    public UploadLimitException() {
        super("Upload limit reached");
    }
}

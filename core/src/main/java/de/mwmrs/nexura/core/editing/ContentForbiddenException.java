package de.mwmrs.nexura.core.editing;

/** The viewer sees the content but lacks the right for this action (403). */
public class ContentForbiddenException extends RuntimeException {

    public ContentForbiddenException(String action) {
        super("Not allowed: " + action, null, false, false);
    }
}

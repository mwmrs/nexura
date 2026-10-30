package de.mwmrs.nexura.core.admin;

/** The role of the caller does not allow the action; answered with 403 at the API. */
public class ActionForbiddenException extends RuntimeException {

    public ActionForbiddenException(String action) {
        super("Forbidden: " + action);
    }
}

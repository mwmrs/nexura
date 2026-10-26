package de.mwmrs.nexura.core.render;

import java.util.List;

/** An editor document violates the block schema (SPEC §7.2); answered with 422 at the API. */
public class InvalidDocumentException extends RuntimeException {

    private final List<String> errors;

    public InvalidDocumentException(List<String> errors) {
        super("Invalid document: " + String.join("; ", errors));
        this.errors = List.copyOf(errors);
    }

    public List<String> errors() {
        return errors;
    }
}

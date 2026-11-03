package de.mwmrs.nexura.app.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * Problem Details (RFC 9457). Carries no internal information; {@code errors} lists rejected
 * input fields (422) with the rule they break.
 */
public record Problem(String type, String title, int status,
        @JsonInclude(JsonInclude.Include.NON_NULL) List<FieldError> errors) {

    public static final String MEDIA_TYPE = "application/problem+json";

    /** Type of the 403 for a sensitive action whose last re-authentication is too old (SPEC §13.3). */
    public static final String REAUTH_REQUIRED = "urn:nexura:problem:reauth-required";

    /** Type of the 409 for deleting a medium that content still refers to (SPEC §5.4). */
    public static final String MEDIA_IN_USE = "urn:nexura:problem:media-in-use";

    public record FieldError(String field, String message) {
    }

    public static Problem of(int status, String title) {
        return new Problem("about:blank", title, status, null);
    }

    public static Problem reauthRequired() {
        return new Problem(REAUTH_REQUIRED, "Re-authentication required", 403, null);
    }

    public static Problem mediaInUse() {
        return new Problem(MEDIA_IN_USE, "Medium in use", 409, null);
    }

    public static Problem invalid(List<FieldError> errors) {
        return new Problem("about:blank", "Unprocessable Content", 422, List.copyOf(errors));
    }
}

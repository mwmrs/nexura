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

    public record FieldError(String field, String message) {
    }

    public static Problem of(int status, String title) {
        return new Problem("about:blank", title, status, null);
    }

    public static Problem invalid(List<FieldError> errors) {
        return new Problem("about:blank", "Unprocessable Content", 422, List.copyOf(errors));
    }
}

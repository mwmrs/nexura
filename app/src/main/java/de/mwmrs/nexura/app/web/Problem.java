package de.mwmrs.nexura.app.web;

/** Problem Details (RFC 9457). Carries no internal information. */
public record Problem(String type, String title, int status) {

    public static final String MEDIA_TYPE = "application/problem+json";

    public static Problem of(int status, String title) {
        return new Problem("about:blank", title, status);
    }
}

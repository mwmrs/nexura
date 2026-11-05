package de.mwmrs.nexura.core.admin;

/**
 * A redirect as the admin sends it. {@code targetPath} is a path of this site or an absolute
 * {@code http(s)} URL and must be empty for 410 Gone.
 */
public record RedirectInput(String sourcePath, String targetPath, Integer statusCode) {
}

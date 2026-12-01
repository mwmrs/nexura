package de.mwmrs.nexura.core.admin;

/**
 * A redirect as the admin sends it. {@code targetPath} is a path of this site or an absolute
 * {@code http(s)} URL and must be empty for 410 Gone. {@code contentId} keeps the content an
 * existing redirect leads to; then {@code targetPath} must be empty. Without it, the redirect
 * gets the fixed target.
 */
public record RedirectInput(String sourcePath, String targetPath, Long contentId, Integer statusCode) {
}

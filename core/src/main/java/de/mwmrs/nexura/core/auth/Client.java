package de.mwmrs.nexura.core.auth;

/** Who sends the request: client IP (from {@code ClientAddress}, never stored) and user agent. */
public record Client(String ip, String userAgent) {
}

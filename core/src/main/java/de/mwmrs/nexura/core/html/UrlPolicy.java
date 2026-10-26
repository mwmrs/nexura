package de.mwmrs.nexura.core.html;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Allowlist for URLs that end up in {@code href} attributes (SPEC §7.2): {@code http},
 * {@code https}, {@code mailto} and relative paths. Everything else, including
 * {@code javascript:}, {@code data:} and protocol-relative URLs, is rejected.
 */
public final class UrlPolicy {

    private static final Set<String> SCHEMES = Set.of("http", "https", "mailto");

    private UrlPolicy() {
    }

    /** The URL if allowed, trimmed; empty otherwise. */
    public static Optional<String> check(String url) {
        if (url == null) {
            return Optional.empty();
        }
        String trimmed = url.strip();
        if (trimmed.isEmpty() || trimmed.startsWith("//") || trimmed.startsWith("\\")
                || trimmed.chars().anyMatch(ch -> ch < 0x20 || ch == 0x7f)) {
            return Optional.empty();
        }
        URI uri;
        try {
            uri = new URI(trimmed);
        } catch (URISyntaxException e) {
            return Optional.empty();
        }
        String scheme = uri.getScheme();
        if (scheme == null) {
            return Optional.of(trimmed);
        }
        return SCHEMES.contains(scheme.toLowerCase(Locale.ROOT)) ? Optional.of(trimmed) : Optional.empty();
    }

    /** Whether the URL leaves the site, i.e. has a scheme other than {@code mailto}. */
    public static boolean isExternal(String url) {
        String lower = url.strip().toLowerCase(Locale.ROOT);
        return lower.startsWith("http:") || lower.startsWith("https:");
    }
}

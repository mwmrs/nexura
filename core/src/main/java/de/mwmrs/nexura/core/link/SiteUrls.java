package de.mwmrs.nexura.core.link;

import de.mwmrs.nexura.core.config.NexuraConfig;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * Absolute addresses of the website for canonicals, OpenGraph, feeds and the sitemap (SPEC §8.3).
 * They are built from {@code nexura.site.base-url}, never from the {@code Host} header. Without a
 * base URL (allowed outside production only) paths stay relative.
 */
@ApplicationScoped
public class SiteUrls {

    private final String base;

    SiteUrls(NexuraConfig config) {
        this.base = config.site().baseUrl().map(url -> url.replaceAll("/+$", "")).orElse("");
    }

    /** {@code path} must start with a slash; absolute URLs are returned unchanged. */
    public String absolute(String path) {
        if (path == null || !path.startsWith("/") || path.startsWith("//")) {
            return path;
        }
        return base + path;
    }
}

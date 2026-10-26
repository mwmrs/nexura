package de.mwmrs.nexura.core.site;

import java.util.Set;

/** First path segments that belong to the system and can never be page slugs (SPEC §8.1). */
public final class ReservedPaths {

    public static final Set<String> SEGMENTS = Set.of("admin", "api", "q", "theme-assets", "media", "login",
            "logout", "account", "password-reset", "invite", "search", "feed", "preview", "category", "tag",
            "author", "page", "sitemap.xml", "robots.txt", ".well-known");

    private ReservedPaths() {
    }

    public static boolean isReserved(String firstSegment) {
        return SEGMENTS.contains(firstSegment);
    }
}

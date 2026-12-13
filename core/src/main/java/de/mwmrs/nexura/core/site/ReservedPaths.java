package de.mwmrs.nexura.core.site;

import java.util.HashSet;
import java.util.Set;

/** First path segments that belong to the system and can never be page slugs (SPEC §8.1). */
public final class ReservedPaths {

    public static final Set<String> SEGMENTS = Set.of("admin", "api", "q", "theme-assets", "media", "login",
            "logout", "account", "password-reset", "invite", "search", "feed", "preview", "category", "tag",
            "author", "page", "sitemap.xml", "robots.txt", ".well-known",
            "favicon.ico", "apple-touch-icon.png", "apple-touch-icon-precomposed.png");

    /** Never looked up in the {@code redirect} table. */
    public static final Set<String> UNREDIRECTED = Set.of("admin", "api", "q", "theme-assets", "media");

    /**
     * No redirect may claim these: besides the paths that are never looked up, sign-in, account,
     * e-mail and invitation links, so that nobody can send {@code /login} to a foreign page.
     * Archives and feeds stay redirectable, because old WordPress URLs live there.
     */
    public static final Set<String> NOT_REDIRECTABLE = union(UNREDIRECTED,
            Set.of("login", "logout", "account", "password-reset", "invite", "preview", ".well-known"));

    private ReservedPaths() {
    }

    public static boolean isReserved(String firstSegment) {
        return SEGMENTS.contains(firstSegment);
    }

    /** The first segment of an absolute path: {@code "/a/b"} → {@code "a"}. */
    public static String firstSegment(String path) {
        int start = path.startsWith("/") ? 1 : 0;
        int end = path.indexOf('/', start);
        return end < 0 ? path.substring(start) : path.substring(start, end);
    }

    private static Set<String> union(Set<String> a, Set<String> b) {
        Set<String> all = new HashSet<>(a);
        all.addAll(b);
        return Set.copyOf(all);
    }
}

package de.mwmrs.nexura.core.setting;

import java.time.ZoneId;
import java.util.List;
import java.util.Locale;

/**
 * Settings of the public site (SPEC §5.3) with their defaults applied.
 *
 * @param frontPagePublic  {@code posts}, {@code widgets} or a page ID
 * @param frontPageMembers {@code none}, {@code posts}, {@code widgets} or a page ID
 * @param postPattern      one of the patterns in {@link #POST_PATTERNS}
 * @param iconMediaId      internal ID of the image used as site icon, null for none
 */
public record SiteSettings(
        String title,
        String tagline,
        ZoneId timezone,
        Locale locale,
        String frontPagePublic,
        String frontPageMembers,
        int postsPerPage,
        String postPattern,
        String activeTheme,
        Long iconMediaId) {

    /** Key of the site icon; the value is the internal media ID. */
    public static final String ICON = "site.icon";

    public static final String PATTERN_DATE = "/{yyyy}/{mm}/{slug}";
    public static final String PATTERN_SLUG = "/{slug}";
    public static final String PATTERN_BLOG = "/blog/{slug}";
    public static final List<String> POST_PATTERNS = List.of(PATTERN_DATE, PATTERN_SLUG, PATTERN_BLOG);
}

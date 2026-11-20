package de.mwmrs.nexura.importer.steps;

import de.mwmrs.nexura.core.setting.SiteSettings;
import java.util.Map;
import java.util.Optional;

/** WordPress {@code permalink_structure} to Nexura's post patterns (SPEC §8.1, §16.2 step 7). */
final class WpPermalinks {

    private static final Map<String, String> PATTERNS = Map.of(
            "/%year%/%monthnum%/%postname%", SiteSettings.PATTERN_DATE,
            "/%postname%", SiteSettings.PATTERN_SLUG,
            "/blog/%postname%", SiteSettings.PATTERN_BLOG);

    private WpPermalinks() {
    }

    /** The matching Nexura pattern; empty for plain links ({@code ?p=123}) and all other structures. */
    static Optional<String> pattern(String structure) {
        if (structure == null) {
            return Optional.empty();
        }
        String s = structure.strip();
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return Optional.ofNullable(PATTERNS.get(s));
    }
}

package de.mwmrs.nexura.core.setting;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.IllformedLocaleException;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jboss.logging.Logger;

/** Typed access to the {@code setting} table. Missing or invalid values fall back to defaults. */
@ApplicationScoped
public class SettingsService {

    private static final Logger LOG = Logger.getLogger(SettingsService.class);

    private final EntityManager entityManager;

    SettingsService(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    public SiteSettings site() {
        Map<String, JsonNode> values = entityManager
                .createQuery("from Setting s where s.key like 'site.%' or s.key like 'reading.%'"
                        + " or s.key like 'permalink.%' or s.key = 'theme.active'", Setting.class)
                .getResultStream()
                .collect(Collectors.toMap(s -> s.key, s -> s.value));
        String pattern = text(values, "permalink.post_pattern", SiteSettings.PATTERN_DATE);
        if (!SiteSettings.POST_PATTERNS.contains(pattern)) {
            LOG.warnf("Unknown permalink.post_pattern %s, using %s", pattern, SiteSettings.PATTERN_DATE);
            pattern = SiteSettings.PATTERN_DATE;
        }
        int postsPerPage = values.containsKey("reading.posts_per_page")
                && values.get("reading.posts_per_page").canConvertToInt()
                ? values.get("reading.posts_per_page").asInt() : 10;
        JsonNode icon = values.get(SiteSettings.ICON);
        return new SiteSettings(
                text(values, "site.title", "Nexura"),
                text(values, "site.tagline", ""),
                parse(values, "site.timezone", ZoneId::of, ZoneId.of("Europe/Berlin")),
                parse(values, "site.locale", tag -> new Locale.Builder().setLanguageTag(tag).build(), Locale.GERMANY),
                text(values, "reading.front_page_public", "posts"),
                text(values, "reading.front_page_members", "none"),
                Math.clamp(postsPerPage, 1, 100),
                pattern,
                text(values, "theme.active", "default"),
                icon != null && icon.canConvertToLong() ? icon.asLong() : null);
    }

    private static String text(Map<String, JsonNode> values, String key, String fallback) {
        JsonNode node = values.get(key);
        return node == null || node.isNull() ? fallback : node.asText();
    }

    private static <T> T parse(Map<String, JsonNode> values, String key, Function<String, T> parser, T fallback) {
        JsonNode node = values.get(key);
        if (node == null || !node.isTextual()) {
            return fallback;
        }
        try {
            return parser.apply(node.asText());
        } catch (DateTimeException | IllformedLocaleException e) {
            LOG.warnf("Invalid setting %s, using default", key);
            return fallback;
        }
    }
}

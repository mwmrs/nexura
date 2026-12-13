package de.mwmrs.nexura.core.widget;

import de.mwmrs.nexura.core.content.ContentFilter;
import de.mwmrs.nexura.core.content.ContentFormat;
import de.mwmrs.nexura.core.link.Permalinks;
import de.mwmrs.nexura.core.term.Taxonomy;
import de.mwmrs.nexura.core.term.Term;
import de.mwmrs.nexura.core.term.TermService;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Turns the settings {@code category}/{@code tag}, {@code format} and {@code maxAgeHours} of the
 * post widgets into a filter.
 */
final class PostFilters {

    private final TermService termService;
    private final Clock clock;

    PostFilters(TermService termService, Clock clock) {
        this.termService = termService;
        this.clock = clock;
    }

    /** The filter for validated settings; empty if a named term does not exist. */
    Optional<ContentFilter> from(Map<String, Object> settings) {
        return terms(settings).map(filter -> {
            ContentFilter result = filter.withFormats(formats(settings));
            return settings.get("maxAgeHours") instanceof Integer hours && hours > 0
                    ? result.publishedSince(OffsetDateTime.now(clock).minusHours(hours)) : result;
        });
    }

    /** Archive of the named category or tag; empty without one or if it does not exist. */
    Optional<String> archiveUrl(Map<String, Object> settings) {
        for (Taxonomy taxonomy : Taxonomy.values()) {
            if (settings.get(key(taxonomy)) instanceof String slug && !slug.isBlank()) {
                return termService.findBySlug(taxonomy, slug).map(Permalinks::term);
            }
        }
        return Optional.empty();
    }

    /** Checks the comma-separated {@code format} setting: the settings schema has no lists. */
    static List<String> checkFormats(Map<String, Object> settings) {
        List<String> errors = new ArrayList<>();
        for (String code : codes(settings)) {
            try {
                ContentFormat.fromCode(code);
            } catch (IllegalArgumentException e) {
                errors.add("format: " + e.getMessage());
            }
        }
        return errors;
    }

    private Optional<ContentFilter> terms(Map<String, Object> settings) {
        for (Taxonomy taxonomy : Taxonomy.values()) {
            if (settings.get(key(taxonomy)) instanceof String slug && !slug.isBlank()) {
                Optional<Term> term = termService.findBySlug(taxonomy, slug);
                return term.map(t -> ContentFilter.term(t.id));
            }
        }
        return Optional.of(ContentFilter.NONE);
    }

    private static Set<ContentFormat> formats(Map<String, Object> settings) {
        Set<ContentFormat> formats = EnumSet.noneOf(ContentFormat.class);
        codes(settings).forEach(code -> formats.add(ContentFormat.fromCode(code)));
        return formats;
    }

    private static List<String> codes(Map<String, Object> settings) {
        return settings.get("format") instanceof String value && !value.isBlank()
                ? Arrays.stream(value.split(",", -1)).map(String::strip).toList() : List.of();
    }

    private static String key(Taxonomy taxonomy) {
        return taxonomy == Taxonomy.CATEGORY ? "category" : "tag";
    }
}

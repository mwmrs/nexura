package de.mwmrs.nexura.core.widget;

import de.mwmrs.nexura.core.content.ContentFilter;
import de.mwmrs.nexura.core.link.Permalinks;
import de.mwmrs.nexura.core.term.Taxonomy;
import de.mwmrs.nexura.core.term.Term;
import de.mwmrs.nexura.core.term.TermService;
import java.util.Map;
import java.util.Optional;

/** Turns the {@code category}/{@code tag} settings into a filter; empty if a named term does not exist. */
final class TermFilters {

    private final TermService termService;

    TermFilters(TermService termService) {
        this.termService = termService;
    }

    Optional<ContentFilter> from(Map<String, Object> settings) {
        for (Taxonomy taxonomy : Taxonomy.values()) {
            if (settings.get(key(taxonomy)) instanceof String slug && !slug.isBlank()) {
                Optional<Term> term = termService.findBySlug(taxonomy, slug);
                return term.map(t -> ContentFilter.term(t.id));
            }
        }
        return Optional.of(ContentFilter.NONE);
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

    private static String key(Taxonomy taxonomy) {
        return taxonomy == Taxonomy.CATEGORY ? "category" : "tag";
    }
}

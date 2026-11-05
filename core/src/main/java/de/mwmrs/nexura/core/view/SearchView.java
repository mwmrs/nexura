package de.mwmrs.nexura.core.view;

import io.quarkus.qute.TemplateData;
import java.util.List;

/**
 * The search page (SPEC §8.1): the query as searched (empty when none was given), the hits of
 * the current page and the pagination over all hits the viewer may read.
 */
@TemplateData
public record SearchView(String query, List<SearchHitView> hits, PaginationView pagination) {

    public SearchView {
        hits = List.copyOf(hits);
    }
}

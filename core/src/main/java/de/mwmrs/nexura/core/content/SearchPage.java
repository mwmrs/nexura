package de.mwmrs.nexura.core.content;

import java.util.List;

/** One page of search hits, with the total number of hits the viewer may read. */
public record SearchPage(List<SearchHit> hits, long total, int page, int pageSize) {

    public static final SearchPage EMPTY = new SearchPage(List.of(), 0, 1, 1);

    public SearchPage {
        hits = List.copyOf(hits);
    }

    public int pageCount() {
        return total == 0 ? 1 : (int) ((total + pageSize - 1) / pageSize);
    }
}

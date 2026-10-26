package de.mwmrs.nexura.core.content;

import java.util.List;

/** One page of a list, with the total number of items the viewer may read. */
public record ContentPage(List<Content> items, long total, int page, int pageSize) {

    public ContentPage {
        items = List.copyOf(items);
    }

    public int pageCount() {
        return total == 0 ? 1 : (int) ((total + pageSize - 1) / pageSize);
    }
}

package de.mwmrs.nexura.core.view;

import io.quarkus.qute.TemplateData;
import java.util.List;

@TemplateData
public record PostsView(List<PostSummaryView> items, PaginationView pagination) {

    public PostsView {
        items = List.copyOf(items);
    }
}

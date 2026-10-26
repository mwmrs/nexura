package de.mwmrs.nexura.core.view;

import io.quarkus.qute.TemplateData;
import java.util.List;

/** A post in lists and widgets. */
@TemplateData
public record PostSummaryView(String title, String url, String excerpt, String publishedIso, String publishedLabel,
        AuthorView author, List<TermView> categories) {

    public PostSummaryView {
        categories = List.copyOf(categories);
    }
}

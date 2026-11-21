package de.mwmrs.nexura.core.view;

import de.mwmrs.nexura.core.media.ImageView;
import io.quarkus.qute.TemplateData;
import java.util.List;

/** A post in lists and widgets. {@code featuredImage} and {@code format} are null without one. */
@TemplateData
public record PostSummaryView(String title, String url, String excerpt, String publishedIso, String publishedLabel,
        AuthorView author, List<TermView> categories, ImageView featuredImage, FormatView format) {

    public PostSummaryView {
        categories = List.copyOf(categories);
    }
}

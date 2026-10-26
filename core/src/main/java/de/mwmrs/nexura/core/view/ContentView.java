package de.mwmrs.nexura.core.view;

import io.quarkus.qute.RawString;
import io.quarkus.qute.TemplateData;
import java.util.List;

/**
 * A post or page in its single view (SPEC §10.5). {@code body} is the rendered, sanitized HTML;
 * {@code isPublic} is false for {@code members} and {@code restricted} content.
 */
@TemplateData
public record ContentView(
        String type,
        String title,
        String slug,
        String url,
        String excerpt,
        RawString body,
        AuthorView author,
        String publishedIso,
        String publishedLabel,
        List<TermView> categories,
        List<TermView> tags,
        String layout,
        SeoView seo,
        boolean isPublic) {

    public ContentView {
        categories = List.copyOf(categories);
        tags = List.copyOf(tags);
    }
}

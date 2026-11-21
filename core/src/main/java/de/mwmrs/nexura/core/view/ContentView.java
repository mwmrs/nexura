package de.mwmrs.nexura.core.view;

import de.mwmrs.nexura.core.media.ImageView;
import io.quarkus.qute.RawString;
import io.quarkus.qute.TemplateData;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A post or page in its single view (SPEC §10.5). {@code body} is the rendered, sanitized HTML;
 * {@code featuredImage} is null without one, {@code format} for posts without a format and for
 * pages; {@code isPublic} is false for {@code members} and {@code restricted} content. Values plugins add ({@code content.readingTime}, SPEC §12) are
 * in {@code extra} and resolved by name through {@link ContentExtrasResolver}; they are null
 * while their plugin is disabled.
 */
@TemplateData
public record ContentView(
        String type,
        String title,
        String slug,
        String url,
        String excerpt,
        RawString body,
        ImageView featuredImage,
        AuthorView author,
        String publishedIso,
        String publishedLabel,
        List<TermView> categories,
        List<TermView> tags,
        String layout,
        FormatView format,
        SeoView seo,
        boolean isPublic,
        Map<String, Object> extra) {

    public ContentView {
        categories = List.copyOf(categories);
        tags = List.copyOf(tags);
        extra = extra == null ? Map.of() : Collections.unmodifiableMap(new HashMap<>(extra));
    }
}

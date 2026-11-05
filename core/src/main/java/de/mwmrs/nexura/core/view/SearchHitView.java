package de.mwmrs.nexura.core.view;

import io.quarkus.qute.TemplateData;
import java.util.List;

/**
 * A search hit. {@code type} is {@code post} or {@code page}; the dates are null for pages. The
 * snippet is plain text in parts, the found terms have {@code match} set.
 */
@TemplateData
public record SearchHitView(String title, String url, String type, String publishedIso, String publishedLabel,
        List<SnippetPartView> snippet) {

    public SearchHitView {
        snippet = List.copyOf(snippet);
    }
}

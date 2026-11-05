package de.mwmrs.nexura.core.content;

import java.util.List;

/**
 * A search hit: the content and a snippet of its text around the search terms. The snippet is
 * plain text in fragments; {@code match} marks the found terms.
 */
public record SearchHit(Content content, List<Fragment> snippet) {

    public SearchHit {
        snippet = List.copyOf(snippet);
    }

    public record Fragment(String text, boolean match) {
    }
}

package de.mwmrs.nexura.plugins.liveblog;

import io.quarkus.qute.TemplateData;

/**
 * An entry in "Das Wichtigste in Kürze": its title, or the beginning of its text without one.
 *
 * @param anchor the fragment of the entry, e.g. {@code eintrag-12}
 */
@TemplateData
public record HighlightView(String anchor, String text) {
}

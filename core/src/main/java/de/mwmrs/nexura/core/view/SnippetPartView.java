package de.mwmrs.nexura.core.view;

import io.quarkus.qute.TemplateData;

/** Part of a search snippet; {@code match} marks a found term. Plain text, escaped by the template. */
@TemplateData
public record SnippetPartView(String text, boolean match) {
}

package de.mwmrs.nexura.plugins.comments;

import io.quarkus.qute.TemplateData;

/**
 * A message after submitting: {@code kind} is {@code success} or {@code error}.
 */
@TemplateData
public record NoticeView(String kind, String message) {
}

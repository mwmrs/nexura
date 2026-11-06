package de.mwmrs.nexura.plugins.comments;

import io.quarkus.qute.TemplateData;

/**
 * The comment form. {@code draft} restores the text of a rejected top-level comment; rejected
 * replies come back in {@link CommentView#replyDraft()}.
 */
@TemplateData
public record FormView(String action, long contentId, String csrf, String stamp, int maxLength, String draft) {
}

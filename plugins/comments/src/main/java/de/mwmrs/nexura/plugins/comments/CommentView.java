package de.mwmrs.nexura.plugins.comments;

import io.quarkus.qute.TemplateData;
import java.util.List;

/**
 * A comment with its visible replies. {@code pending} only appears for the author's own comments;
 * {@code replyDraft} is the text of the visitor's rejected reply to it, otherwise null.
 */
@TemplateData
public record CommentView(long id, String anchor, String authorName, String createdIso, String createdLabel,
        List<ParagraphView> paragraphs, boolean pending, boolean own, boolean canReply, String replyDraft,
        List<CommentView> replies) {
}

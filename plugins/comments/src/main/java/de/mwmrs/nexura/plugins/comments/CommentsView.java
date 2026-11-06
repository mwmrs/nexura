package de.mwmrs.nexura.plugins.comments;

import io.quarkus.qute.TemplateData;
import java.util.List;

/**
 * The template data {@code comments} (SPEC §10.5): the visible thread and, for signed-in visitors, the form.
 *
 * @param loginUrl for guests while comments are open, otherwise null
 * @param form     for signed-in visitors while comments are open, otherwise null
 * @param notice   the result of the visitor's last submission, otherwise null
 */
@TemplateData
public record CommentsView(int count, List<CommentView> items, boolean open, String loginUrl, FormView form,
        NoticeView notice) {
}

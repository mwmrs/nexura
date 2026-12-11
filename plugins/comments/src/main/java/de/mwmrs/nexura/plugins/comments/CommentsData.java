package de.mwmrs.nexura.plugins.comments;

import de.mwmrs.nexura.plugin.PageContext;
import de.mwmrs.nexura.plugin.PluginSettings;
import de.mwmrs.nexura.plugin.PluginUser;
import de.mwmrs.nexura.plugin.SiteSettingsInfo;
import de.mwmrs.nexura.plugin.TemplateDataContributor;
import de.mwmrs.nexura.plugin.Visitor;
import de.mwmrs.nexura.plugin.content.ContentAccess;
import de.mwmrs.nexura.plugin.content.ContentInfo;
import de.mwmrs.nexura.plugin.security.FormSecurity;
import de.mwmrs.nexura.plugin.text.PlainText;
import jakarta.enterprise.context.ApplicationScoped;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Template data {@code comments} for single posts and pages. Guests get only approved comments
 * and a login link, which depend on the page alone (their pages are cached); signed-in visitors
 * also get their own pending comments, the form and the outcome of their last submission.
 */
@ApplicationScoped
public class CommentsData implements TemplateDataContributor {

    private final ContentAccess contents;
    private final Visitor visitor;
    private final FormSecurity forms;
    private final PluginSettings pluginSettings;
    private final SiteSettingsInfo site;
    private final CommentRepository repository;
    private final CommentFlash flash;

    CommentsData(ContentAccess contents, Visitor visitor, FormSecurity forms, PluginSettings pluginSettings,
            SiteSettingsInfo site, CommentRepository repository, CommentFlash flash) {
        this.contents = contents;
        this.visitor = visitor;
        this.forms = forms;
        this.pluginSettings = pluginSettings;
        this.site = site;
        this.repository = repository;
        this.flash = flash;
    }

    @Override
    public Map<String, Object> contribute(PageContext page) {
        if (page.content() == null || page.content().id() == null || page.path().startsWith("/preview/")) {
            return Map.of();
        }
        Optional<ContentInfo> found = contents.readable(page.content().id());
        if (found.isEmpty()) {
            return Map.of();
        }
        ContentInfo content = found.get();
        Comments.Settings settings = Comments.Settings.of(pluginSettings);
        boolean open = settings.enabled() && content.commentsEnabled();
        PluginUser user = page.viewer().signedIn() ? visitor.user().orElse(null) : null;
        String csrf = user == null || !open ? null : forms.csrfToken();

        Optional<CommentFlash.Flash> last = user == null ? Optional.empty() : flash.take(user.id(), content.id());
        Long draftParent = last.map(CommentFlash.Flash::parentId).orElse(null);
        String draft = last.map(CommentFlash.Flash::draft).orElse(null);
        FormView form = csrf == null ? null : new FormView(Comments.FORM_ACTION, content.id(), csrf,
                forms.issueStamp(Comments.stampPurpose(content.id())), settings.maxLength(),
                draftParent == null ? draft : null);

        Long viewerId = user == null ? null : user.id();
        List<CommentRepository.Row> rows = repository.visible(content.id(), viewerId);
        if (rows.isEmpty() && !open && last.isEmpty()) {
            return Map.of();
        }
        ZoneId zone = site.timezone();
        Locale locale = site.locale();
        DateTimeFormatter label = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.LONG, FormatStyle.SHORT)
                .withLocale(locale);
        int[] count = {0};
        List<CommentView> items = ThreadBuilder.<CommentRepository.Row, CommentView>build(rows,
                CommentRepository.Row::id, CommentRepository.Row::parentId, (row, replies) -> {
                    count[0]++;
                    boolean pending = !"approved".equals(row.status());
                    boolean canReply = form != null && !pending && row.depth() + 1 < settings.maxDepth();
                    return new CommentView(row.id(), "comment-" + row.id(), row.authorName(),
                            row.createdAt().atZone(zone).toOffsetDateTime().toString(),
                            row.createdAt().atZone(zone).format(label),
                            ParagraphView.of(PlainText.paragraphs(row.body())), pending,
                            viewerId != null && viewerId.equals(row.userId()),
                            canReply, canReply && Long.valueOf(row.id()).equals(draftParent) ? nonNull(draft) : null,
                            replies);
                });
        String loginUrl = user == null && open && !page.viewer().signedIn()
                ? "/login?next=" + URLEncoder.encode(page.path(), StandardCharsets.UTF_8) + "%23comments"
                : null;
        NoticeView notice = last.map(f -> f.notice().view()).orElse(null);
        return Map.of("comments", new CommentsView(count[0], items, open, loginUrl, form, notice));
    }

    private static String nonNull(String draft) {
        return draft == null ? "" : draft;
    }
}

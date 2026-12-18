package de.mwmrs.nexura.plugins.liveblog;

import de.mwmrs.nexura.plugin.PluginSettings;
import de.mwmrs.nexura.plugin.PluginUser;
import de.mwmrs.nexura.plugin.SiteCache;
import de.mwmrs.nexura.plugin.Visitor;
import de.mwmrs.nexura.plugin.content.EditorialAccess;
import de.mwmrs.nexura.plugin.content.EditorialInfo;
import de.mwmrs.nexura.plugin.security.SecurityLog;
import de.mwmrs.nexura.plugin.text.PlainText;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.transaction.Transactional;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.core.Response;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Posting to liveblogs (SPEC §12), for the admin page and API tokens. Everything needs the right
 * to edit the post (SPEC §6.2), and the post must have the format {@code liveblog}; other posts are
 * answered like missing ones (404). A closed liveblog takes no new entries (409), but its entries
 * can still be corrected or deleted. Invalid text, an overlong title or a label that the settings do
 * not offer is answered with 422; an entry keeps its label when the setting drops it.
 */
@ApplicationScoped
public class LiveblogService {

    /** Most liveblogs in the list of the admin page. */
    static final int LIST_LIMIT = 100;
    /** Entries in the admin page's view of one liveblog. */
    static final int RECENT = 50;

    /** A liveblog the visitor may post to. */
    public record BlogSummary(@NotNull Long id, @NotNull String title, @NotNull String status, @NotNull String url,
            @NotNull Boolean closed, @NotNull Long entryCount, Instant lastEntryAt) {
    }

    /**
     * A liveblog with its newest entries, newest first.
     *
     * @param maxLength       the most characters of an entry (setting {@code maxEntryLength})
     * @param labels          the labels to choose from
     * @param highlightLabels the labels whose entries appear in "Das Wichtigste in Kürze"
     */
    public record BlogDetail(@NotNull Long id, @NotNull String title, @NotNull String status, @NotNull String url,
            @NotNull Boolean closed, @NotNull Integer maxLength, @NotNull List<String> labels,
            @NotNull List<String> highlightLabels, @NotNull List<EntryItem> entries) {
    }

    /** An entry as the admin page and the API show it; {@code body} is the markup as written. */
    public record EntryItem(@NotNull Long id, @NotNull String body, String title, String label,
            @NotNull String authorName, @NotNull Instant createdAt, Instant updatedAt) {
    }

    /**
     * A new or changed entry. {@code body} is plain text with a little markup (links
     * {@code [Text](https://…)}, {@code **bold**}, {@code *italic*}, lists with {@code - });
     * {@code title} and {@code label} are optional, the label one of the blog's {@code labels}.
     */
    public record EntryInput(String body, String title, String label) {

        /** Text only, e.g. from older API clients. */
        public EntryInput(String body) {
            this(body, null, null);
        }
    }

    /** Closes ({@code true}) or reopens a liveblog. */
    public record ClosedInput(Boolean closed) {
    }

    private static final Set<String> STAFF = Set.of("admin", "editor", "author", "contributor");

    private final Visitor visitor;
    private final EditorialAccess editorial;
    private final LiveblogRepository repository;
    private final PluginSettings pluginSettings;
    private final SiteCache siteCache;
    private final SecurityLog securityLog;
    private final Event<LiveblogChanged> changed;

    LiveblogService(Visitor visitor, EditorialAccess editorial, LiveblogRepository repository,
            PluginSettings pluginSettings, SiteCache siteCache, SecurityLog securityLog,
            Event<LiveblogChanged> changed) {
        this.changed = changed;
        this.visitor = visitor;
        this.editorial = editorial;
        this.repository = repository;
        this.pluginSettings = pluginSettings;
        this.siteCache = siteCache;
        this.securityLog = securityLog;
    }

    /** The liveblogs the visitor may post to, most recently changed post first. */
    public List<BlogSummary> list() {
        staff();
        List<EditorialInfo> posts = editorial.writable(Liveblog.FORMAT, LIST_LIMIT).stream()
                .filter(post -> "post".equals(post.type()))
                .toList();
        if (posts.isEmpty()) {
            return List.of();
        }
        Long[] ids = posts.stream().map(EditorialInfo::id).toArray(Long[]::new);
        Map<Long, LiveblogRepository.Stats> stats = repository.stats(ids);
        Set<Long> closed = Set.copyOf(repository.closed(ids));
        return posts.stream().map(post -> {
            LiveblogRepository.Stats s = stats.get(post.id());
            return new BlogSummary(post.id(), post.title(), post.status(), post.url(), closed.contains(post.id()),
                    s == null ? 0L : s.count(), s == null ? null : s.newest());
        }).toList();
    }

    public BlogDetail detail(long contentId) {
        staff();
        EditorialInfo post = liveblog(contentId);
        boolean closed = repository.blog(contentId).map(LiveblogRepository.Blog::closed).orElse(false);
        List<EntryItem> entries = repository.entries(contentId, RECENT).stream().map(LiveblogService::item).toList();
        Liveblog.Settings settings = Liveblog.Settings.of(pluginSettings);
        return new BlogDetail(post.id(), post.title(), post.status(), post.url(), closed, settings.maxEntryLength(),
                settings.choices(), settings.highlightLabels(), entries);
    }

    @Transactional
    public EntryItem create(long contentId, EntryInput input) {
        PluginUser user = staff();
        liveblog(contentId);
        LiveblogRepository.Text text = text(input, null);
        if (repository.lock(contentId).closed()) {
            throw new ClientErrorException(Response.Status.CONFLICT);
        }
        long seq = repository.nextSeq(contentId);
        long id = repository.insert(contentId, user.id(), authorName(user), text, seq);
        changed(contentId, "entry " + id);
        return item(repository.entry(contentId, id).orElseThrow());
    }

    @Transactional
    public EntryItem update(long contentId, long entryId, EntryInput input) {
        staff();
        liveblog(contentId);
        repository.lock(contentId);
        LiveblogRepository.Entry entry = repository.entry(contentId, entryId).orElseThrow(NotFoundException::new);
        LiveblogRepository.Text text = text(input, entry.label());
        if (!text.equals(new LiveblogRepository.Text(entry.body(), entry.title(), entry.label()))) {
            repository.update(entryId, text, repository.nextSeq(contentId));
            changed(contentId, "entry " + entryId + " changed");
        }
        return item(repository.entry(contentId, entryId).orElseThrow());
    }

    @Transactional
    public void delete(long contentId, long entryId) {
        staff();
        liveblog(contentId);
        repository.lock(contentId);
        repository.entry(contentId, entryId).orElseThrow(NotFoundException::new);
        repository.delete(entryId, repository.nextSeq(contentId));
        changed(contentId, "entry " + entryId + " deleted");
        securityLog.record(Liveblog.ID, "liveblog_entry_deleted", Map.of("content", contentId, "entry", entryId));
    }

    @Transactional
    public BlogDetail setClosed(long contentId, ClosedInput input) {
        PluginUser user = staff();
        liveblog(contentId);
        if (input == null || input.closed() == null) {
            throw new ClientErrorException(422);
        }
        boolean closed = input.closed();
        if (repository.lock(contentId).closed() != closed) {
            repository.nextSeq(contentId);
            repository.setClosed(contentId, closed, user.id());
            changed(contentId, closed ? "closed" : "reopened");
            securityLog.record(Liveblog.ID, closed ? "liveblog_closed" : "liveblog_reopened",
                    Map.of("content", contentId));
        }
        return detail(contentId);
    }

    /** Reports a change to the render cache and, after the commit, to the open streams. */
    private void changed(long contentId, String what) {
        siteCache.changed("liveblog " + contentId + " " + what);
        changed.fire(new LiveblogChanged(contentId));
    }

    /** The signed-in staff member; 403 for members (the endpoints let only staff roles in anyway). */
    private PluginUser staff() {
        PluginUser user = visitor.user().orElseThrow(ForbiddenException::new);
        if (!STAFF.contains(user.role())) {
            throw new ForbiddenException();
        }
        return user;
    }

    /** The post if it is a liveblog the visitor may edit; 404 otherwise, like a missing one. */
    private EditorialInfo liveblog(long contentId) {
        return editorial.writable(contentId)
                .filter(post -> "post".equals(post.type()) && Liveblog.FORMAT.equals(post.format()))
                .orElseThrow(NotFoundException::new);
    }

    /**
     * The normalized text, title and label; 422 if the text is empty or too long, the title too
     * long or the label not offered. {@code currentLabel}, the label the entry has, stays allowed.
     */
    private LiveblogRepository.Text text(EntryInput input, String currentLabel) {
        Liveblog.Settings settings = Liveblog.Settings.of(pluginSettings);
        String body = PlainText.normalize(input == null ? null : input.body());
        if (body.isEmpty() || PlainText.length(body) > settings.maxEntryLength()) {
            throw new ClientErrorException(422);
        }
        String title = input.title() == null ? ""
                : PlainText.normalize(input.title()).replaceAll("\\s+", " ");
        if (PlainText.length(title) > Liveblog.TITLE_LENGTH) {
            throw new ClientErrorException(422);
        }
        String label = input.label() == null ? "" : input.label().strip();
        if (!label.isEmpty() && !label.equals(currentLabel) && !settings.choices().contains(label)) {
            throw new ClientErrorException(422);
        }
        return new LiveblogRepository.Text(body, title.isEmpty() ? null : title, label.isEmpty() ? null : label);
    }

    private static String authorName(PluginUser user) {
        String name = user.displayName() == null ? "" : user.displayName().strip();
        return name.isEmpty() ? "Redaktion" : name.length() > 200 ? name.substring(0, 200) : name;
    }

    private static EntryItem item(LiveblogRepository.Entry entry) {
        return new EntryItem(entry.id(), entry.body(), entry.title(), entry.label(), entry.authorName(),
                entry.createdAt(), entry.updatedAt());
    }
}

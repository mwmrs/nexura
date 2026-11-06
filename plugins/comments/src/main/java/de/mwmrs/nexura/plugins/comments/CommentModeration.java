package de.mwmrs.nexura.plugins.comments;

import de.mwmrs.nexura.plugin.PluginUser;
import de.mwmrs.nexura.plugin.SiteCache;
import de.mwmrs.nexura.plugin.Visitor;
import de.mwmrs.nexura.plugin.content.EditorialAccess;
import de.mwmrs.nexura.plugin.content.EditorialInfo;
import de.mwmrs.nexura.plugin.security.SecurityLog;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.core.Response;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Moderation in the admin (SPEC §9): admins and editors moderate the comments below every content
 * they see in the admin, authors those below their own content. Comments outside that scope are
 * answered like missing ones (404). Only admins and editors delete, and only spam or trash.
 */
@ApplicationScoped
public class CommentModeration {

    static final int PAGE_SIZE = 25;
    static final List<String> STATUSES = List.of("pending", "approved", "spam", "trash");
    private static final Set<String> DELETABLE = Set.of("spam", "trash");

    /** A comment in the moderation list. */
    public record CommentItem(@NotNull Long id, @NotNull Long contentId, @NotNull String contentTitle,
            @NotNull String contentType, @NotNull String contentStatus, @NotNull String contentUrl,
            Long parentId, @NotNull Integer depth, @NotNull String authorName, @NotNull String body,
            @NotNull String status, @NotNull Instant createdAt, Instant moderatedAt) {
    }

    /**
     * One page of a status.
     *
     * @param counts    comments per status in the viewer's scope, every status included
     * @param canDelete whether the viewer may delete spam and trash
     */
    public record CommentPage(@NotNull List<CommentItem> items, @NotNull Long total, @NotNull Integer page,
            @NotNull Integer pageSize, @NotNull Map<String, Long> counts, @NotNull Boolean canDelete) {
    }

    /** New status of a comment. */
    public record CommentStatusInput(String status) {
    }

    private final Visitor visitor;
    private final EditorialAccess editorial;
    private final CommentRepository repository;
    private final SiteCache siteCache;
    private final SecurityLog securityLog;

    CommentModeration(Visitor visitor, EditorialAccess editorial, CommentRepository repository, SiteCache siteCache,
            SecurityLog securityLog) {
        this.visitor = visitor;
        this.editorial = editorial;
        this.repository = repository;
        this.siteCache = siteCache;
        this.securityLog = securityLog;
    }

    public CommentPage list(String status, int page) {
        PluginUser user = moderator();
        String wanted = status == null || status.isEmpty() ? "pending" : status;
        if (!STATUSES.contains(wanted)) {
            throw new NotFoundException();
        }
        int current = Math.max(page, 1);
        Long[] scope = scope(user);
        Map<String, Long> counts = new java.util.LinkedHashMap<>();
        Map<String, Long> found = scope.length == 0 ? Map.of() : repository.counts(scope);
        for (String s : STATUSES) {
            counts.put(s, found.getOrDefault(s, 0L));
        }
        List<CommentRepository.Moderated> rows = scope.length == 0 ? List.of()
                : repository.page(scope, wanted, (current - 1) * PAGE_SIZE, PAGE_SIZE);
        Map<Long, EditorialInfo> contents = editorial.describe(
                rows.stream().map(CommentRepository.Moderated::contentId).distinct().toList());
        List<CommentItem> items = rows.stream()
                .filter(row -> contents.containsKey(row.contentId()))
                .map(row -> item(row, contents.get(row.contentId())))
                .toList();
        return new CommentPage(items, counts.get(wanted), current, PAGE_SIZE, counts, mayDelete(user));
    }

    @Transactional
    public CommentItem moderate(long id, CommentStatusInput input) {
        PluginUser user = moderator();
        String status = input == null ? null : input.status();
        if (status == null || !STATUSES.contains(status)) {
            throw new ClientErrorException(Response.Status.BAD_REQUEST);
        }
        CommentRepository.Moderated comment = inScope(user, id);
        if (!comment.status().equals(status)) {
            repository.moderate(id, status, user.id());
            if (comment.status().equals("approved") || status.equals("approved")) {
                siteCache.changed("comment " + id + " " + status);
            }
            if (status.equals("spam")) {
                securityLog.record(Comments.ID, "comment_spam", Map.of("comment", id, "content", comment.contentId()));
            }
        }
        CommentRepository.Moderated updated = repository.find(id).orElseThrow(NotFoundException::new);
        return item(updated, editorial.describe(List.of(updated.contentId())).get(updated.contentId()));
    }

    @Transactional
    public void delete(long id) {
        PluginUser user = moderator();
        CommentRepository.Moderated comment = inScope(user, id);
        if (!mayDelete(user)) {
            throw new ForbiddenException();
        }
        if (!DELETABLE.contains(comment.status())) {
            throw new ClientErrorException(Response.Status.CONFLICT);
        }
        int replies = repository.delete(id);
        securityLog.record(Comments.ID, "comment_deleted",
                Map.of("comment", id, "content", comment.contentId(), "status", comment.status(), "replies", replies));
    }

    /** The signed-in moderator; 403 for every other role. */
    private PluginUser moderator() {
        PluginUser user = visitor.user().orElseThrow(ForbiddenException::new);
        if (!Comments.MODERATOR_ROLES.contains(user.role()) && !user.role().equals("author")) {
            throw new ForbiddenException();
        }
        return user;
    }

    private Long[] scope(PluginUser user) {
        Set<Long> ids = Comments.MODERATOR_ROLES.contains(user.role()) ? editorial.visibleIds() : editorial.ownIds();
        return ids.toArray(Long[]::new);
    }

    /** The comment if the user may moderate it; 404 otherwise, like a missing one. */
    private CommentRepository.Moderated inScope(PluginUser user, long id) {
        CommentRepository.Moderated comment = repository.find(id).orElseThrow(NotFoundException::new);
        EditorialInfo content = editorial.describe(List.of(comment.contentId())).get(comment.contentId());
        if (content == null || !Comments.MODERATOR_ROLES.contains(user.role()) && !content.own()) {
            throw new NotFoundException();
        }
        return comment;
    }

    private static boolean mayDelete(PluginUser user) {
        return Comments.MODERATOR_ROLES.contains(user.role());
    }

    private static CommentItem item(CommentRepository.Moderated row, EditorialInfo content) {
        Objects.requireNonNull(content);
        return new CommentItem(row.id(), row.contentId(), content.title(), content.type(), content.status(), content.url(),
                row.parentId(), row.depth(), row.authorName(), row.body(), row.status(), row.createdAt(),
                row.moderatedAt());
    }
}

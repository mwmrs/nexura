package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.content.AccessControl;
import de.mwmrs.nexura.core.content.AccessControl.Condition;
import de.mwmrs.nexura.core.content.Content;
import de.mwmrs.nexura.core.content.ContentFormat;
import de.mwmrs.nexura.core.content.ContentStatus;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.editing.ContentEditor;
import de.mwmrs.nexura.core.link.Permalinks;
import de.mwmrs.nexura.core.setting.SettingsService;
import de.mwmrs.nexura.plugin.content.EditorialInfo;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Content for admin pages of plugins (SPEC §12): what the viewer sees in the admin, by
 * {@link ContentEditor#visible}, applied inside the query. Members and guests see nothing.
 */
@ApplicationScoped
public class PluginEditorial {

    private final EntityManager entityManager;
    private final ContentEditor contentEditor;
    private final Permalinks permalinks;
    private final SettingsService settings;
    private final AccessControl accessControl;

    PluginEditorial(EntityManager entityManager, ContentEditor contentEditor, Permalinks permalinks,
            SettingsService settings, AccessControl accessControl) {
        this.accessControl = accessControl;
        this.entityManager = entityManager;
        this.contentEditor = contentEditor;
        this.permalinks = permalinks;
        this.settings = settings;
    }

    public Set<Long> visibleIds(Viewer viewer) {
        return ids(viewer, false);
    }

    public Set<Long> ownIds(Viewer viewer) {
        return ids(viewer, true);
    }

    public Map<Long, EditorialInfo> describe(Viewer viewer, Collection<Long> ids) {
        if (!isStaff(viewer) || ids.isEmpty()) {
            return Map.of();
        }
        Condition visible = contentEditor.visible(viewer);
        Map<Long, EditorialInfo> result = new LinkedHashMap<>();
        visible.bind(entityManager.createQuery("from Content c where c.id in :ids and " + visible.hql(),
                        Content.class))
                .setParameter("ids", Set.copyOf(ids))
                // a list, not a stream: permalinks may query the parents of pages
                .getResultList()
                .forEach(content -> result.put(content.id, info(viewer, content)));
        return result;
    }

    /** The content if the viewer may edit it, except the trash. */
    public Optional<EditorialInfo> writable(Viewer viewer, long id) {
        if (!isStaff(viewer)) {
            return Optional.empty();
        }
        Condition writable = accessControl.writable(viewer, "c");
        return writable.bind(entityManager.createQuery("from Content c where c.id = :id and c.status <> :trash and "
                        + writable.hql(), Content.class))
                .setParameter("id", id)
                .setParameter("trash", ContentStatus.TRASH)
                .getResultStream()
                .findFirst()
                .map(content -> info(viewer, content));
    }

    /** Content of the given format that the viewer may edit, except the trash, newest change first. */
    public List<EditorialInfo> writable(Viewer viewer, String format, int limit) {
        if (!isStaff(viewer) || limit <= 0) {
            return List.of();
        }
        ContentFormat contentFormat;
        try {
            contentFormat = ContentFormat.fromCode(format);
        } catch (IllegalArgumentException e) {
            return List.of();
        }
        Condition writable = accessControl.writable(viewer, "c");
        return writable.bind(entityManager.createQuery("from Content c where c.format = :format"
                        + " and c.status <> :trash and " + writable.hql() + " order by c.updatedAt desc, c.id desc",
                        Content.class))
                .setParameter("format", contentFormat)
                .setParameter("trash", ContentStatus.TRASH)
                .setMaxResults(limit)
                // a list, not a stream: permalinks may query the parents of pages
                .getResultList()
                .stream()
                .map(content -> info(viewer, content))
                .toList();
    }

    private EditorialInfo info(Viewer viewer, Content content) {
        return new EditorialInfo(content.id, content.type.code(), content.title, content.status.code(),
                url(content), Objects.equals(content.authorId, viewer.userId()),
                content.format == null ? null : content.format.code());
    }

    /** Whether the content is visible to the viewer in the admin. */
    public boolean visible(Viewer viewer, long id) {
        return !describe(viewer, Set.of(id)).isEmpty();
    }

    private Set<Long> ids(Viewer viewer, boolean own) {
        if (!isStaff(viewer)) {
            return Set.of();
        }
        Condition visible = contentEditor.visible(viewer);
        var query = visible.bind(entityManager.createQuery("select c.id from Content c where "
                + (own ? "c.authorId = :me and " : "") + visible.hql(), Long.class));
        if (own) {
            query.setParameter("me", viewer.userId());
        }
        return new LinkedHashSet<>(query.getResultList());
    }

    /**
     * The permalink; for a post that was never published the one it would get if it were published
     * now, as in the preview. Built on a copy: the managed entity stays untouched.
     */
    private String url(Content content) {
        if (content.type == ContentType.POST && content.publishedAt == null) {
            Content unpublished = new Content();
            unpublished.type = ContentType.POST;
            unpublished.slug = content.slug;
            unpublished.publishedAt = OffsetDateTime.now();
            return Permalinks.post(unpublished, settings.site());
        }
        return permalinks.of(content, settings.site());
    }

    private static boolean isStaff(Viewer viewer) {
        return viewer.isAuthenticated() && viewer.role().isStaff();
    }
}

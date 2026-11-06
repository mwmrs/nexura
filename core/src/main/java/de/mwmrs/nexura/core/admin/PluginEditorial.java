package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.content.AccessControl.Condition;
import de.mwmrs.nexura.core.content.Content;
import de.mwmrs.nexura.core.editing.ContentEditor;
import de.mwmrs.nexura.core.link.Permalinks;
import de.mwmrs.nexura.core.setting.SettingsService;
import de.mwmrs.nexura.plugin.content.EditorialInfo;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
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

    PluginEditorial(EntityManager entityManager, ContentEditor contentEditor, Permalinks permalinks,
            SettingsService settings) {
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
                .forEach(content -> result.put(content.id, new EditorialInfo(content.id, content.type.code(),
                        content.title, content.status.code(), permalinks.of(content, settings.site()),
                        Objects.equals(content.authorId, viewer.userId()))));
        return result;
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

    private static boolean isStaff(Viewer viewer) {
        return viewer.isAuthenticated() && viewer.role().isStaff();
    }
}

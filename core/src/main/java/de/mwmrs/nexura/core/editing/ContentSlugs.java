package de.mwmrs.nexura.core.editing;

import de.mwmrs.nexura.core.content.Content;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.site.ReservedPaths;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;

/**
 * Uniqueness of content slugs (SPEC §5.2, §8.1): posts are unique by slug, pages by parent and
 * slug, and top-level pages cannot take reserved system paths. Shared by the editor and the
 * importer.
 */
@ApplicationScoped
public class ContentSlugs {

    private final EntityManager entityManager;

    ContentSlugs(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    public static boolean isReserved(Content content, String slug) {
        return content.type == ContentType.PAGE && content.parentId == null && ReservedPaths.isReserved(slug);
    }

    /** True if another item of the same type (and for pages the same parent) has the slug. */
    public boolean isTaken(Content content, String slug) {
        String hql = content.type == ContentType.POST
                ? "select count(c) from Content c where c.type = :type and c.slug = :slug and c.id <> :id"
                : "select count(c) from Content c where c.type = :type and c.slug = :slug and c.id <> :id"
                        + " and c.parentId is not distinct from :parent";
        var query = entityManager.createQuery(hql, Long.class)
                .setParameter("type", content.type)
                .setParameter("slug", slug)
                .setParameter("id", content.id == null ? -1L : content.id);
        if (content.type == ContentType.PAGE) {
            query.setParameter("parent", content.parentId);
        }
        return query.getSingleResult() > 0;
    }

    /**
     * {@code base} itself if it is free, otherwise {@code base-2}, {@code base-3} …; an empty base
     * becomes {@code seite} or {@code beitrag}.
     */
    public String unique(Content content, String base) {
        String start = base == null || base.isEmpty() ? (content.type == ContentType.PAGE ? "seite" : "beitrag") : base;
        start = start.substring(0, Math.min(start.length(), Slugs.MAX_LENGTH - 6)).replaceAll("-+$", "");
        String candidate = start;
        for (int n = 2; isReserved(content, candidate) || isTaken(content, candidate); n++) {
            candidate = start + "-" + n;
        }
        return candidate;
    }
}

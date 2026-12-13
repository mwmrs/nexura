package de.mwmrs.nexura.core.content;

import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.content.AccessControl.Condition;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Reads content for a viewer. Every query includes the {@link AccessControl} condition and, for
 * the public site, the "live" condition (published and publication time reached).
 */
@ApplicationScoped
public class ContentService {

    static final String LIVE = "c.status = :live and c.publishedAt <= :now";
    private static final String NEWEST_FIRST = " order by c.publishedAt desc, c.id desc";

    private final EntityManager entityManager;
    private final AccessControl accessControl;
    private final Clock clock;

    ContentService(EntityManager entityManager, AccessControl accessControl, Clock clock) {
        this.entityManager = entityManager;
        this.accessControl = accessControl;
        this.clock = clock;
    }

    /** A live post by slug. */
    public ContentLookup findPost(Viewer viewer, String slug) {
        return lookup(viewer, entityManager.createQuery(
                        "from Content c where c.type = :type and c.slug = :slug and " + LIVE, Content.class)
                .setParameter("type", ContentType.POST)
                .setParameter("slug", slug));
    }

    /** A live page by its slug path, e.g. {@code [ueber-uns, team]}. Ancestors must exist, not be live. */
    public ContentLookup findPage(Viewer viewer, List<String> path) {
        if (path.isEmpty()) {
            return new ContentLookup.NotFound();
        }
        Long parentId = null;
        for (String slug : path.subList(0, path.size() - 1)) {
            Optional<Long> ancestor = entityManager.createQuery("select c.id from Content c where c.type = :type"
                            + " and c.slug = :slug and c.parentId is not distinct from :parent and c.status <> :trash",
                            Long.class)
                    .setParameter("type", ContentType.PAGE)
                    .setParameter("slug", slug)
                    .setParameter("parent", parentId)
                    .setParameter("trash", ContentStatus.TRASH)
                    .getResultStream()
                    .findFirst();
            if (ancestor.isEmpty()) {
                return new ContentLookup.NotFound();
            }
            parentId = ancestor.get();
        }
        return lookup(viewer, entityManager.createQuery("from Content c where c.type = :type and c.slug = :slug"
                        + " and c.parentId is not distinct from :parent and " + LIVE, Content.class)
                .setParameter("type", ContentType.PAGE)
                .setParameter("slug", path.getLast())
                .setParameter("parent", parentId));
    }

    /** A live item of any type by ID, e.g. the static front page. */
    public ContentLookup findById(Viewer viewer, long id) {
        return lookup(viewer, entityManager.createQuery("from Content c where c.id = :id and " + LIVE, Content.class)
                .setParameter("id", id));
    }

    /** Live posts the viewer may read, newest first. {@code page} starts at 1. */
    public ContentPage listPosts(Viewer viewer, ContentFilter filter, int page, int pageSize) {
        if (page < 1 || pageSize < 1) {
            throw new IllegalArgumentException("page and pageSize start at 1");
        }
        Query where = postsWhere(viewer, filter);
        long total = where.bind(entityManager.createQuery("select count(c) from Content c where " + where.hql,
                Long.class)).getSingleResult();
        List<Content> items = where.bind(entityManager.createQuery(
                        "select c from Content c where " + where.hql + NEWEST_FIRST, Content.class))
                .setFirstResult((page - 1) * pageSize)
                .setMaxResults(pageSize)
                .getResultList();
        return new ContentPage(items, total, page, pageSize);
    }

    /** Up to {@code limit} live posts the viewer may read, newest first, skipping the first {@code offset}. */
    public List<Content> recentPosts(Viewer viewer, ContentFilter filter, int offset, int limit) {
        if (offset < 0 || limit < 1) {
            throw new IllegalArgumentException("offset starts at 0, limit at 1");
        }
        Query where = postsWhere(viewer, filter);
        return where.bind(entityManager.createQuery(
                        "select c from Content c where " + where.hql + NEWEST_FIRST, Content.class))
                .setFirstResult(offset)
                .setMaxResults(limit)
                .getResultList();
    }

    public Optional<Content> latestPost(Viewer viewer, ContentFilter filter) {
        Query where = postsWhere(viewer, filter);
        return where.bind(entityManager.createQuery(
                        "select c from Content c where " + where.hql + NEWEST_FIRST, Content.class))
                .setMaxResults(1)
                .getResultStream()
                .findFirst();
    }

    /** The next newer ({@code newer}) or older post the viewer may read, for previous/next links. */
    public Optional<Content> adjacentPost(Viewer viewer, Content current, boolean newer) {
        Query where = postsWhere(viewer, ContentFilter.NONE);
        String hql = newer
                ? " and (c.publishedAt > :at or (c.publishedAt = :at and c.id > :id))"
                        + " order by c.publishedAt asc, c.id asc"
                : " and (c.publishedAt < :at or (c.publishedAt = :at and c.id < :id))" + NEWEST_FIRST;
        return where.bind(entityManager.createQuery("select c from Content c where " + where.hql + hql, Content.class))
                .setParameter("at", current.publishedAt)
                .setParameter("id", current.id)
                .setMaxResults(1)
                .getResultStream()
                .findFirst();
    }

    /** Live readable content by ID, for building links (e.g. menu items). */
    public List<Content> readableLive(Viewer viewer, Collection<Long> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        Condition readable = accessControl.readable(viewer, "c");
        return readable.bind(entityManager.createQuery("from Content c where c.id in :ids and "
                        + LIVE + " and " + readable.hql(), Content.class))
                .setParameter("ids", ids)
                .setParameter("live", ContentStatus.PUBLISHED)
                .setParameter("now", now())
                .getResultList();
    }

    /** Live posts and pages the viewer may read, most recently updated first (for the sitemap). */
    public List<Content> liveContent(Viewer viewer, int limit) {
        Condition readable = accessControl.readable(viewer, "c");
        return readable.bind(entityManager.createQuery("from Content c where c.type in :types and "
                        + LIVE + " and " + readable.hql() + " order by c.updatedAt desc, c.id desc", Content.class))
                .setParameter("types", List.of(ContentType.POST, ContentType.PAGE))
                .setParameter("live", ContentStatus.PUBLISHED)
                .setParameter("now", now())
                .setMaxResults(limit)
                .getResultList();
    }

    /** IDs of the authors with at least one live post the viewer may read. */
    public List<Long> authorsWithPosts(Viewer viewer) {
        Query where = postsWhere(viewer, ContentFilter.NONE);
        return where.bind(entityManager.createQuery(
                        "select distinct c.authorId from Content c where " + where.hql, Long.class))
                .getResultList();
    }

    /** Slug path of a page from the root, e.g. {@code [ueber-uns, team]}. */
    public List<String> pagePath(Content page) {
        @SuppressWarnings("unchecked")
        List<String> path = entityManager.createNativeQuery("""
                        WITH RECURSIVE up (id, parent_id, slug, depth) AS (
                            SELECT id, parent_id, slug, 0 FROM content WHERE id = ?1
                            UNION ALL
                            SELECT c.id, c.parent_id, c.slug, up.depth + 1
                            FROM content c JOIN up ON c.id = up.parent_id
                            WHERE up.depth < 32
                        )
                        SELECT slug FROM up ORDER BY depth DESC""", String.class)
                .setParameter(1, page.id)
                .getResultList();
        return path;
    }

    private ContentLookup lookup(Viewer viewer, TypedQuery<Content> query) {
        Optional<Content> candidate = query
                .setParameter("live", ContentStatus.PUBLISHED)
                .setParameter("now", now())
                .getResultStream()
                .findFirst();
        if (candidate.isEmpty()) {
            return new ContentLookup.NotFound();
        }
        Content content = candidate.get();
        if (accessControl.canRead(viewer, content.id)) {
            return new ContentLookup.Found(content);
        }
        if (!viewer.isAuthenticated()
                && accessControl.effectiveVisibility(content.id).orElse(null) == Visibility.MEMBERS) {
            return new ContentLookup.LoginRequired();
        }
        return new ContentLookup.NotFound();
    }

    private Query postsWhere(Viewer viewer, ContentFilter filter) {
        Condition readable = accessControl.readable(viewer, "c");
        Map<String, Object> parameters = new HashMap<>(readable.parameters());
        parameters.put("type", ContentType.POST);
        parameters.put("live", ContentStatus.PUBLISHED);
        parameters.put("now", now());
        StringBuilder hql = new StringBuilder("c.type = :type and " + LIVE + " and " + readable.hql());
        if (filter.termId() != null) {
            hql.append(" and exists (select 1 from ContentTerm ct where ct.contentId = c.id and ct.termId = :term)");
            parameters.put("term", filter.termId());
        }
        if (filter.authorId() != null) {
            hql.append(" and c.authorId = :author");
            parameters.put("author", filter.authorId());
        }
        if (!filter.formats().isEmpty()) {
            hql.append(" and c.format in :formats");
            parameters.put("formats", filter.formats());
        }
        if (filter.publishedAfter() != null) {
            hql.append(" and c.publishedAt >= :after");
            parameters.put("after", filter.publishedAfter());
        }
        if (!filter.excluded().isEmpty()) {
            hql.append(" and c.id not in :excluded");
            parameters.put("excluded", filter.excluded());
        }
        return new Query(hql.toString(), parameters);
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(clock);
    }

    private record Query(String hql, Map<String, Object> parameters) {

        <Q extends jakarta.persistence.Query> Q bind(Q query) {
            parameters.forEach(query::setParameter);
            return query;
        }
    }
}

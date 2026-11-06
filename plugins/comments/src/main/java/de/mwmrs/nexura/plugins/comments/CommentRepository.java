package de.mwmrs.nexura.plugins.comments;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;

/**
 * The table {@code plg_comments_comment}, through native SQL: the plugin's migrations run after
 * Hibernate's schema validation, so it has no entities. Callers must have checked that the
 * visitor may read the content (site) or moderate it (admin).
 */
@ApplicationScoped
class CommentRepository {

    /** Most comments shown below one content. */
    static final int LIMIT = 1000;

    record Row(long id, Long parentId, int depth, Long userId, String authorName, String body, String status,
            Instant createdAt) {
    }

    private final EntityManager entityManager;

    CommentRepository(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /** Approved comments of the content, plus the viewer's own pending ones, oldest first. */
    List<Row> visible(long contentId, Long viewerId) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager.createNativeQuery("""
                        SELECT id, parent_id, depth, user_id, author_name, body, status, created_at
                        FROM plg_comments_comment
                        WHERE content_id = ?1
                          AND (status = 'approved' OR (status = 'pending' AND user_id = cast(?2 AS bigint)))
                        ORDER BY created_at, id
                        LIMIT""" + " " + LIMIT)
                .setParameter(1, contentId)
                .setParameter(2, viewerId)
                .getResultList();
        return rows.stream().map(CommentRepository::row).toList();
    }

    /** The depth of an approved comment of this content; empty if there is none. */
    Optional<Integer> approvedDepth(long commentId, long contentId) {
        @SuppressWarnings("unchecked")
        List<Number> depth = entityManager.createNativeQuery("""
                        SELECT depth FROM plg_comments_comment
                        WHERE id = ?1 AND content_id = ?2 AND status = 'approved'""")
                .setParameter(1, commentId)
                .setParameter(2, contentId)
                .getResultList();
        return depth.stream().findFirst().map(Number::intValue);
    }

    /** Inserts a comment and returns its ID; must run in a transaction. */
    long insert(long contentId, Long parentId, int depth, long userId, String authorName, String body,
            String status, String ipHash) {
        Number id = (Number) entityManager.createNativeQuery("""
                        INSERT INTO plg_comments_comment
                            (content_id, parent_id, depth, user_id, author_name, body, status, ip_hash)
                        VALUES (?1, cast(?2 AS bigint), ?3, ?4, ?5, ?6, ?7, cast(?8 AS text))
                        RETURNING id""")
                .setParameter(1, contentId)
                .setParameter(2, parentId)
                .setParameter(3, depth)
                .setParameter(4, userId)
                .setParameter(5, authorName)
                .setParameter(6, body)
                .setParameter(7, status)
                .setParameter(8, ipHash)
                .getSingleResult();
        return id.longValue();
    }

    /** A comment as the moderation sees it. */
    record Moderated(long id, long contentId, Long parentId, int depth, String authorName, String body,
            String status, Instant createdAt, Instant moderatedAt) {
    }

    /** The comment; empty if it does not exist. */
    Optional<Moderated> find(long id) {
        return moderated("WHERE id = ?1", 1, 0, query -> query.setParameter(1, id)).stream().findFirst();
    }

    /**
     * One page of comments with this status below the given content, newest first.
     *
     * @param contentIds the content the viewer may moderate; never empty
     */
    List<Moderated> page(Long[] contentIds, String status, int offset, int limit) {
        return moderated("WHERE content_id = ANY(?1) AND status = ?2", limit, offset,
                query -> query.setParameter(1, contentIds).setParameter(2, status));
    }

    /** Number of comments per status below the given content. */
    Map<String, Long> counts(Long[] contentIds) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager.createNativeQuery("""
                        SELECT status, count(*) FROM plg_comments_comment
                        WHERE content_id = ANY(?1) GROUP BY status""")
                .setParameter(1, contentIds)
                .getResultList();
        Map<String, Long> counts = new HashMap<>();
        for (Object[] row : rows) {
            counts.put((String) row[0], ((Number) row[1]).longValue());
        }
        return counts;
    }

    /** Sets the status and the moderator; must run in a transaction. */
    void moderate(long id, String status, long moderatorId) {
        entityManager.createNativeQuery("""
                        UPDATE plg_comments_comment
                        SET status = ?2, moderated_by = ?3, moderated_at = now()
                        WHERE id = ?1""")
                .setParameter(1, id)
                .setParameter(2, status)
                .setParameter(3, moderatorId)
                .executeUpdate();
    }

    /**
     * Deletes the comment with all replies below it (the foreign key cascades) and returns how many
     * replies went with it; must run in a transaction.
     */
    int delete(long id) {
        Number replies = (Number) entityManager.createNativeQuery("""
                        WITH RECURSIVE below(id) AS (
                            SELECT id FROM plg_comments_comment WHERE parent_id = ?1
                            UNION ALL
                            SELECT c.id FROM plg_comments_comment c JOIN below b ON c.parent_id = b.id)
                        SELECT count(*) FROM below""")
                .setParameter(1, id)
                .getSingleResult();
        entityManager.createNativeQuery("DELETE FROM plg_comments_comment WHERE id = ?1")
                .setParameter(1, id)
                .executeUpdate();
        return replies.intValue();
    }

    private List<Moderated> moderated(String where, int limit, int offset, UnaryOperator<Query> parameters) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = parameters.apply(entityManager.createNativeQuery("""
                        SELECT id, content_id, parent_id, depth, author_name, body, status, created_at, moderated_at
                        FROM plg_comments_comment
                        """ + where + " ORDER BY created_at DESC, id DESC LIMIT " + limit + " OFFSET " + offset))
                .getResultList();
        return rows.stream().map(r -> new Moderated(((Number) r[0]).longValue(), ((Number) r[1]).longValue(),
                r[2] == null ? null : ((Number) r[2]).longValue(), ((Number) r[3]).intValue(), (String) r[4],
                (String) r[5], (String) r[6], instant(r[7]), r[8] == null ? null : instant(r[8]))).toList();
    }

    private static Row row(Object[] r) {
        return new Row(((Number) r[0]).longValue(), r[1] == null ? null : ((Number) r[1]).longValue(),
                ((Number) r[2]).intValue(), r[3] == null ? null : ((Number) r[3]).longValue(),
                (String) r[4], (String) r[5], (String) r[6], instant(r[7]));
    }

    private static Instant instant(Object value) {
        return switch (value) {
            case Instant instant -> instant;
            case OffsetDateTime offset -> offset.toInstant();
            case Timestamp timestamp -> timestamp.toInstant();
            default -> throw new IllegalStateException("unexpected timestamp type " + value.getClass());
        };
    }
}

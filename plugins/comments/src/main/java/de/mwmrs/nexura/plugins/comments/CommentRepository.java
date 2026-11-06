package de.mwmrs.nexura.plugins.comments;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/**
 * The table {@code plg_comments_comment}, through native SQL: the plugin's migrations run after
 * Hibernate's schema validation, so it has no entities. Callers must have checked that the
 * visitor may read the content.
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

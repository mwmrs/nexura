package de.mwmrs.nexura.plugins.liveblog;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The tables {@code plg_liveblog_blog} and {@code plg_liveblog_entry}, through native SQL: the
 * plugin's migrations run after Hibernate's schema validation, so it has no entities. Callers must
 * have checked that the visitor may read the post (site) or edit it (admin and API).
 */
@ApplicationScoped
class LiveblogRepository {

    /** Most entries shown in one liveblog. */
    static final int LIMIT = 1000;

    /** The state of a liveblog; a post without any entry and never closed has none. */
    record Blog(long contentId, Instant closedAt, long lastSeq) {

        boolean closed() {
            return closedAt != null;
        }
    }

    /** An entry that is not deleted. */
    record Entry(long id, long contentId, Long userId, String authorName, String body, Instant createdAt,
            Instant updatedAt, long seq, String title, String label) {
    }

    /** The columns that {@link #entry(Object[])} reads, in its order. */
    private static final String COLUMNS = "id, content_id, user_id, author_name, body, created_at, updated_at, seq,"
            + " title, label";

    /** A change since a given number: an entry as it is now, or the marker of a deleted one. */
    record Change(Entry entry, boolean deleted) {
    }

    /** What an editor writes: the text, and optionally a title and a label. */
    record Text(String body, String title, String label) {
    }

    /** Number of entries and the time of the newest one. */
    record Stats(long count, Instant newest) {
    }

    private final EntityManager entityManager;

    LiveblogRepository(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /** The liveblog's state; empty if nothing was ever posted or changed. */
    Optional<Blog> blog(long contentId) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager.createNativeQuery("""
                        SELECT content_id, closed_at, last_seq FROM plg_liveblog_blog WHERE content_id = ?1""")
                .setParameter(1, contentId)
                .getResultList();
        return rows.stream().findFirst().map(LiveblogRepository::blog);
    }

    /**
     * Creates the liveblog's row if needed, locks it until the end of the transaction and returns
     * it. Every change takes this lock first, so changes of one liveblog run one after another and
     * their change numbers follow the commit order. Must run in a transaction.
     */
    Blog lock(long contentId) {
        entityManager.createNativeQuery("""
                        INSERT INTO plg_liveblog_blog (content_id) VALUES (?1) ON CONFLICT (content_id) DO NOTHING""")
                .setParameter(1, contentId)
                .executeUpdate();
        Object[] row = (Object[]) entityManager.createNativeQuery("""
                        SELECT content_id, closed_at, last_seq FROM plg_liveblog_blog
                        WHERE content_id = ?1 FOR UPDATE""")
                .setParameter(1, contentId)
                .getSingleResult();
        return blog(row);
    }

    /** The next change number of a liveblog locked with {@link #lock}. */
    long nextSeq(long contentId) {
        Number seq = (Number) entityManager.createNativeQuery("""
                        UPDATE plg_liveblog_blog SET last_seq = last_seq + 1 WHERE content_id = ?1
                        RETURNING last_seq""")
                .setParameter(1, contentId)
                .getSingleResult();
        return seq.longValue();
    }

    /** Closes or reopens a liveblog locked with {@link #lock}. */
    void setClosed(long contentId, boolean closed, long userId) {
        entityManager.createNativeQuery("""
                        UPDATE plg_liveblog_blog
                        SET closed_at = CASE WHEN cast(?2 AS boolean) THEN now() END,
                            closed_by = CASE WHEN cast(?2 AS boolean) THEN cast(?3 AS bigint) END
                        WHERE content_id = ?1""")
                .setParameter(1, contentId)
                .setParameter(2, closed)
                .setParameter(3, userId)
                .executeUpdate();
    }

    /** The entries that are not deleted, newest first. */
    List<Entry> entries(long contentId, int limit) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager.createNativeQuery("""
                        SELECT %s
                        FROM plg_liveblog_entry
                        WHERE content_id = ?1 AND deleted_at IS NULL
                        ORDER BY created_at DESC, id DESC
                        LIMIT""".formatted(COLUMNS) + " " + Math.min(limit, LIMIT))
                .setParameter(1, contentId)
                .getResultList();
        return rows.stream().map(LiveblogRepository::entry).toList();
    }

    /** The entry of this liveblog if it is not deleted. */
    Optional<Entry> entry(long contentId, long id) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager.createNativeQuery("""
                        SELECT %s
                        FROM plg_liveblog_entry
                        WHERE id = ?1 AND content_id = ?2 AND deleted_at IS NULL""".formatted(COLUMNS))
                .setParameter(1, id)
                .setParameter(2, contentId)
                .getResultList();
        return rows.stream().findFirst().map(LiveblogRepository::entry);
    }

    /** Entries changed after the given change number (deleted ones as markers), oldest change first. */
    List<Change> changes(long contentId, long afterSeq) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager.createNativeQuery("""
                        SELECT %s, deleted_at
                        FROM plg_liveblog_entry
                        WHERE content_id = ?1 AND seq > ?2
                        ORDER BY seq
                        LIMIT""".formatted(COLUMNS) + " " + LIMIT)
                .setParameter(1, contentId)
                .setParameter(2, afterSeq)
                .getResultList();
        return rows.stream().map(r -> new Change(entry(r), r[10] != null)).toList();
    }

    /** The newest entries that are not deleted and carry one of the labels, newest first. */
    List<Entry> labelled(long contentId, String[] labels, int limit) {
        if (labels.length == 0 || limit <= 0) {
            return List.of();
        }
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager.createNativeQuery("""
                        SELECT %s
                        FROM plg_liveblog_entry
                        WHERE content_id = ?1 AND deleted_at IS NULL AND label = ANY(?2)
                        ORDER BY created_at DESC, id DESC
                        LIMIT""".formatted(COLUMNS) + " " + Math.min(limit, LIMIT))
                .setParameter(1, contentId)
                .setParameter(2, labels)
                .getResultList();
        return rows.stream().map(LiveblogRepository::entry).toList();
    }

    /** Number of entries and the newest per liveblog, for the given posts. */
    Map<Long, Stats> stats(Long[] contentIds) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager.createNativeQuery("""
                        SELECT content_id, count(*), max(created_at) FROM plg_liveblog_entry
                        WHERE content_id = ANY(?1) AND deleted_at IS NULL GROUP BY content_id""")
                .setParameter(1, contentIds)
                .getResultList();
        Map<Long, Stats> stats = new HashMap<>();
        for (Object[] row : rows) {
            stats.put(((Number) row[0]).longValue(), new Stats(((Number) row[1]).longValue(), instant(row[2])));
        }
        return stats;
    }

    /** The closed liveblogs among the given posts. */
    List<Long> closed(Long[] contentIds) {
        @SuppressWarnings("unchecked")
        List<Number> rows = entityManager.createNativeQuery("""
                        SELECT content_id FROM plg_liveblog_blog
                        WHERE content_id = ANY(?1) AND closed_at IS NOT NULL""")
                .setParameter(1, contentIds)
                .getResultList();
        return rows.stream().map(Number::longValue).toList();
    }

    /** Inserts an entry into a liveblog locked with {@link #lock} and returns its ID. */
    long insert(long contentId, long userId, String authorName, Text text, long seq) {
        Number id = (Number) entityManager.createNativeQuery("""
                        INSERT INTO plg_liveblog_entry (content_id, user_id, author_name, body, title, label, seq)
                        VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7)
                        RETURNING id""")
                .setParameter(1, contentId)
                .setParameter(2, userId)
                .setParameter(3, authorName)
                .setParameter(4, text.body())
                .setParameter(5, text.title())
                .setParameter(6, text.label())
                .setParameter(7, seq)
                .getSingleResult();
        return id.longValue();
    }

    /** Replaces text, title and label of an entry of a liveblog locked with {@link #lock}. */
    void update(long id, Text text, long seq) {
        entityManager.createNativeQuery("""
                        UPDATE plg_liveblog_entry SET body = ?2, title = ?3, label = ?4, updated_at = now(), seq = ?5
                        WHERE id = ?1 AND deleted_at IS NULL""")
                .setParameter(1, id)
                .setParameter(2, text.body())
                .setParameter(3, text.title())
                .setParameter(4, text.label())
                .setParameter(5, seq)
                .executeUpdate();
    }

    /** Marks an entry of a liveblog locked with {@link #lock} as deleted and drops text, title and label. */
    void delete(long id, long seq) {
        entityManager.createNativeQuery("""
                        UPDATE plg_liveblog_entry SET body = '', title = NULL, label = NULL, deleted_at = now(), seq = ?2
                        WHERE id = ?1 AND deleted_at IS NULL""")
                .setParameter(1, id)
                .setParameter(2, seq)
                .executeUpdate();
    }

    private static Blog blog(Object[] r) {
        return new Blog(((Number) r[0]).longValue(), r[1] == null ? null : instant(r[1]), ((Number) r[2]).longValue());
    }

    private static Entry entry(Object[] r) {
        return new Entry(((Number) r[0]).longValue(), ((Number) r[1]).longValue(),
                r[2] == null ? null : ((Number) r[2]).longValue(), (String) r[3], (String) r[4], instant(r[5]),
                r[6] == null ? null : instant(r[6]), ((Number) r[7]).longValue(), (String) r[8], (String) r[9]);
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

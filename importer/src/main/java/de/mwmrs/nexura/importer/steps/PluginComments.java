package de.mwmrs.nexura.importer.steps;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/**
 * The comment table of the plugin {@code comments} ({@code plg_comments_comment}), through native
 * SQL like the plugin itself (SPEC §16.2 step 5). The importer does not depend on the plugin
 * module, which would bring an HTTP server into the command line tool; the columns are those of
 * the plugin's migration {@code V1__comments.sql}, which {@code WordPressImportTest} runs.
 */
@ApplicationScoped
class PluginComments {

    static final String PLUGIN = "comments";
    static final int DEFAULT_MAX_DEPTH = 3;

    private final EntityManager entityManager;

    PluginComments(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /** Why comments cannot be imported now; empty if they can. */
    Optional<String> unavailable() {
        List<?> enabled = entityManager.createNativeQuery("SELECT enabled FROM plugin WHERE id = ?1")
                .setParameter(1, PLUGIN)
                .getResultList();
        if (enabled.isEmpty() || !Boolean.TRUE.equals(enabled.getFirst())) {
            return Optional.of("Das Plugin „comments“ ist nicht aktiv (bzw. die App lief noch nie mit ihm);"
                    + " Kommentare werden nicht importiert. Plugin aktivieren und den Schritt mit"
                    + " `--only=comments` wiederholen.");
        }
        Object table = entityManager.createNativeQuery("SELECT cast(to_regclass('plg_comments_comment') AS text)")
                .getSingleResult();
        if (table == null) {
            return Optional.of("Die Tabelle des Plugins „comments“ fehlt; erst die App starten, dann den Schritt mit"
                    + " `--only=comments` wiederholen.");
        }
        return Optional.empty();
    }

    /** The plugin's setting {@code maxDepth} (1–10), its default if unset. */
    int maxDepth() {
        List<?> rows = entityManager.createNativeQuery("SELECT settings ->> 'maxDepth' FROM plugin WHERE id = ?1")
                .setParameter(1, PLUGIN)
                .getResultList();
        Object value = rows.isEmpty() ? null : rows.getFirst();
        try {
            return value == null ? DEFAULT_MAX_DEPTH : Math.clamp(Integer.parseInt(value.toString()), 1, 10);
        } catch (NumberFormatException e) {
            return DEFAULT_MAX_DEPTH;
        }
    }

    /** The depth of the comment; empty if it no longer exists. */
    Optional<Integer> depth(long id) {
        List<?> rows = entityManager.createNativeQuery("SELECT depth FROM plg_comments_comment WHERE id = ?1")
                .setParameter(1, id)
                .getResultList();
        return rows.isEmpty() ? Optional.empty() : Optional.of(((Number) rows.getFirst()).intValue());
    }

    /** The parent of the comment, null for a top-level one. */
    Long parent(long id) {
        Object parent = entityManager.createNativeQuery("SELECT parent_id FROM plg_comments_comment WHERE id = ?1")
                .setParameter(1, id)
                .getSingleResult();
        return parent == null ? null : ((Number) parent).longValue();
    }

    /** A comment as imported: no IP address (SPEC §16.2), never moderated. */
    record Row(long contentId, Long parentId, int depth, Long userId, String authorName, String authorEmail,
            String authorUrl, String body, String status, OffsetDateTime createdAt) {
    }

    long insert(Row row) {
        Number id = (Number) entityManager.createNativeQuery("""
                        INSERT INTO plg_comments_comment
                            (content_id, parent_id, depth, user_id, author_name, author_email, author_url, body,
                             status, created_at)
                        VALUES (?1, cast(?2 AS bigint), ?3, cast(?4 AS bigint), ?5, cast(?6 AS text),
                                cast(?7 AS text), ?8, ?9, ?10)
                        RETURNING id""")
                .setParameter(1, row.contentId())
                .setParameter(2, row.parentId())
                .setParameter(3, row.depth())
                .setParameter(4, row.userId())
                .setParameter(5, row.authorName())
                .setParameter(6, row.authorEmail())
                .setParameter(7, row.authorUrl())
                .setParameter(8, row.body())
                .setParameter(9, row.status())
                .setParameter(10, row.createdAt())
                .getSingleResult();
        return id.longValue();
    }
}

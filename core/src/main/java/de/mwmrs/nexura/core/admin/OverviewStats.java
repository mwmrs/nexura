package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.admin.Overview.ContentCounts;
import de.mwmrs.nexura.core.admin.Overview.MediaCounts;
import de.mwmrs.nexura.core.admin.Overview.TermCounts;
import de.mwmrs.nexura.core.admin.Overview.UserCounts;
import de.mwmrs.nexura.core.admin.SystemInfo.StorageInfo;
import de.mwmrs.nexura.core.config.NexuraConfig;
import de.mwmrs.nexura.core.content.AccessControl.Condition;
import de.mwmrs.nexura.core.content.ContentStatus;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.editing.ContentEditor;
import de.mwmrs.nexura.core.media.MediaFormat;
import de.mwmrs.nexura.core.media.MediaKind;
import de.mwmrs.nexura.core.media.MediaRules;
import de.mwmrs.nexura.core.media.MediaStorage;
import de.mwmrs.nexura.core.plugin.PluginRegistry;
import de.mwmrs.nexura.core.plugin.PluginStates;
import de.mwmrs.nexura.core.term.Taxonomy;
import de.mwmrs.nexura.core.theme.Theme;
import de.mwmrs.nexura.core.theme.ThemeRegistry;
import io.quarkus.flyway.FlywayDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.persistence.EntityManager;
import java.lang.management.ManagementFactory;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.jboss.logging.Logger;

/**
 * The figures of the admin overview (SPEC §15). Read only. Content and media are counted with the
 * same conditions as the admin lists ({@link ContentEditor#visible}, {@link MediaRules#libraryVisible})
 * inside the query; redirects for admins and editors, accounts and the system for admins only.
 */
@ApplicationScoped
public class OverviewStats {

    private static final Logger LOG = Logger.getLogger(OverviewStats.class);
    /** The overview waits at most this long for the object storage. */
    private static final Duration STORAGE_TIMEOUT = Duration.ofSeconds(2);

    private final EntityManager entityManager;
    private final ContentEditor contentEditor;
    private final MediaRules mediaRules;
    private final MediaStorage storage;
    private final String storageEndpoint;
    private final ThemeRegistry themes;
    private final PluginRegistry plugins;
    private final PluginStates pluginStates;
    private final Instance<Flyway> flyway;
    private final Clock clock;
    private final BuildInfo build = BuildInfo.load();
    /** Read once: the schema only changes with a restart (migrations run at startup). */
    private volatile String schemaVersion;

    OverviewStats(EntityManager entityManager, ContentEditor contentEditor, MediaRules mediaRules,
            MediaStorage storage, NexuraConfig config, ThemeRegistry themes, PluginRegistry plugins,
            PluginStates pluginStates, @FlywayDataSource("migration") Instance<Flyway> flyway, Clock clock) {
        this.entityManager = entityManager;
        this.contentEditor = contentEditor;
        this.mediaRules = mediaRules;
        this.storage = storage;
        this.storageEndpoint = endpoint(config.media().s3().endpoint());
        this.themes = themes;
        this.plugins = plugins;
        this.pluginStates = pluginStates;
        this.flyway = flyway;
        this.clock = clock;
    }

    /**
     * Not transactional itself: Flyway reads its history through the migration datasource, which
     * must not be enlisted in the transaction of the counting queries, and the object storage is
     * asked without holding a database connection.
     */
    public Overview overview(Viewer viewer) {
        String schema = viewer.isAdmin() ? schemaVersion() : null;
        StorageInfo storageInfo = viewer.isAdmin()
                ? new StorageInfo(storageEndpoint, storage.bucket(), storage.reachable(STORAGE_TIMEOUT))
                : null;
        return QuarkusTransaction.joiningExisting().call(() -> count(viewer, schema, storageInfo));
    }

    private Overview count(Viewer viewer, String schema, StorageInfo storageInfo) {
        Map<ContentType, Map<ContentStatus, Long>> content = content(viewer);
        boolean manager = MediaRules.isManager(viewer);
        return new Overview(
                counts(content.get(ContentType.POST)),
                counts(content.get(ContentType.PAGE)),
                media(viewer, manager),
                new TermCounts(terms(Taxonomy.CATEGORY), terms(Taxonomy.TAG)),
                manager ? count("select count(r) from Redirect r") : null,
                viewer.isAdmin() ? users() : null,
                viewer.isAdmin() ? system(schema, storageInfo) : null);
    }

    private Map<ContentType, Map<ContentStatus, Long>> content(Viewer viewer) {
        Condition visible = contentEditor.visible(viewer);
        List<Object[]> rows = visible.bind(entityManager.createQuery("select c.type, c.status, count(c)"
                        + " from Content c where " + visible.hql() + " group by c.type, c.status", Object[].class))
                .getResultList();
        Map<ContentType, Map<ContentStatus, Long>> result = new EnumMap<>(ContentType.class);
        for (Object[] row : rows) {
            result.computeIfAbsent((ContentType) row[0], type -> new EnumMap<>(ContentStatus.class))
                    .put((ContentStatus) row[1], (Long) row[2]);
        }
        return result;
    }

    private static ContentCounts counts(Map<ContentStatus, Long> byStatus) {
        Map<ContentStatus, Long> counts = byStatus == null ? Map.of() : byStatus;
        return new ContentCounts(counts.getOrDefault(ContentStatus.PUBLISHED, 0L),
                counts.getOrDefault(ContentStatus.SCHEDULED, 0L), counts.getOrDefault(ContentStatus.PENDING, 0L),
                counts.getOrDefault(ContentStatus.DRAFT, 0L), counts.getOrDefault(ContentStatus.TRASH, 0L));
    }

    private MediaCounts media(Viewer viewer, boolean manager) {
        Condition visible = mediaRules.libraryVisible(viewer);
        List<Object[]> rows = visible.bind(entityManager.createQuery("select m.format, count(m),"
                        + " coalesce(sum(m.sizeBytes), 0) from Media m where " + visible.hql() + " group by m.format",
                        Object[].class))
                .getResultList();
        Map<MediaKind, Long> kinds = new EnumMap<>(MediaKind.class);
        long bytes = 0;
        for (Object[] row : rows) {
            kinds.merge(((MediaFormat) row[0]).kind(), (Long) row[1], Long::sum);
            bytes += ((Number) row[2]).longValue();
        }
        Long missingAlt = null;
        if (manager) {
            missingAlt = entityManager.createQuery("select count(m) from Media m where m.deletedAt is null"
                            + " and coalesce(m.altText, '') = '' and m.format in :images", Long.class)
                    .setParameter("images", MediaFormat.of(MediaKind.IMAGE))
                    .getSingleResult();
        }
        return new MediaCounts(kinds.getOrDefault(MediaKind.IMAGE, 0L), kinds.getOrDefault(MediaKind.AUDIO, 0L),
                kinds.getOrDefault(MediaKind.VIDEO, 0L), kinds.getOrDefault(MediaKind.PDF, 0L),
                manager ? bytes : null, missingAlt);
    }

    private long terms(Taxonomy taxonomy) {
        return entityManager.createQuery("select count(t) from Term t where t.taxonomy = :taxonomy", Long.class)
                .setParameter("taxonomy", taxonomy)
                .getSingleResult();
    }

    private UserCounts users() {
        Map<Role, Long> roles = new EnumMap<>(Role.class);
        for (Object[] row : entityManager.createQuery("select u.role, count(u) from AppUser u where u.active = true"
                + " group by u.role", Object[].class).getResultList()) {
            roles.put((Role) row[0], (Long) row[1]);
        }
        long locked = entityManager.createQuery("select count(u) from AppUser u where u.lockedUntil > :now",
                        Long.class)
                .setParameter("now", OffsetDateTime.now(clock))
                .getSingleResult();
        return new UserCounts(roles.getOrDefault(Role.ADMIN, 0L), roles.getOrDefault(Role.EDITOR, 0L),
                roles.getOrDefault(Role.AUTHOR, 0L), roles.getOrDefault(Role.CONTRIBUTOR, 0L),
                roles.getOrDefault(Role.MEMBER, 0L),
                count("select count(u) from AppUser u where u.active = false"),
                locked,
                count("select count(u) from AppUser u where u.active = true and u.passwordHash is null"),
                count("select count(g) from UserGroup g"));
    }

    private SystemInfo system(String schema, StorageInfo storageInfo) {
        Theme theme = themes.active();
        long enabled = plugins.all().stream().filter(plugin -> pluginStates.enabled(plugin.id())).count();
        String postgres = (String) entityManager.createNativeQuery("SELECT current_setting('server_version')")
                .getSingleResult();
        return new SystemInfo(build.version(), build.commit(), build.builtAt(),
                Instant.ofEpochMilli(ManagementFactory.getRuntimeMXBean().getStartTime())
                        .atOffset(OffsetDateTime.now(clock).getOffset()),
                Runtime.version().toString(), postgres, schema, storageInfo,
                new SystemInfo.ThemeInfo(theme.name(), theme.title(), theme.version()),
                enabled, (long) plugins.all().size());
    }

    /** Scheme, host and port of the endpoint: user info, path, query and fragment are left out. */
    static String endpoint(String configured) {
        try {
            URI uri = new URI(configured);
            if (uri.getScheme() != null && uri.getHost() != null) {
                return uri.getScheme() + "://" + uri.getHost() + (uri.getPort() < 0 ? "" : ":" + uri.getPort());
            }
        } catch (URISyntaxException e) {
            // shown as unknown below
        }
        return "?";
    }

    /** The latest applied core migration; {@code null} if Flyway's history cannot be read. */
    private String schemaVersion() {
        String version = schemaVersion;
        if (version == null && flyway.isResolvable()) {
            try {
                MigrationInfo current = flyway.get().info().current();
                version = current == null || current.getVersion() == null ? null : current.getVersion().getVersion();
                schemaVersion = version;
            } catch (RuntimeException e) {
                LOG.warnf("Could not read the schema version: %s", e.getMessage());
            }
        }
        return version;
    }

    private long count(String query) {
        return entityManager.createQuery(query, Long.class).getSingleResult();
    }
}

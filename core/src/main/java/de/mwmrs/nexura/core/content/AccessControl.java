package de.mwmrs.nexura.core.content;

import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.content.ContentAcl.PrincipalType;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * The single place where access to content is decided (SPEC §6).
 *
 * <p>{@link #permitted} returns a query condition, so lists, pagination and counts are filtered
 * in the database. {@link #canRead}, {@link #canWrite} and {@link #canDelete} evaluate the very
 * same condition for one item; there is no second implementation of the rules that could drift
 * apart.
 *
 * <p>Reading (§6.2): admins read everything; owners read their own content; any ACL entry of the
 * user or one of their groups on the effective source grants read, since every level includes
 * reading; otherwise the visibility of the effective source decides: {@code public} for all,
 * {@code members} for signed-in users. Editors have no extra read rights beyond that, since they
 * cover exactly {@code public} and {@code members}.
 *
 * <p>Writing and deleting: admins; owners; editors when the effective visibility is
 * {@code public} or {@code members}; ACL entries of at least that level. Only staff roles get
 * these rights (members are capped at reading), and contributors only while the content is a
 * draft or pending review.
 *
 * <p>The effective source is the content itself, or for pages with {@code acl_inherit} the
 * nearest ancestor without inheritance.
 */
@ApplicationScoped
public class AccessControl {

    private static final List<Visibility> EDITOR_VISIBILITIES = List.of(Visibility.PUBLIC, Visibility.MEMBERS);
    private static final List<ContentStatus> CONTRIBUTOR_STATUSES = List.of(ContentStatus.DRAFT, ContentStatus.PENDING);

    private final EntityManager entityManager;

    AccessControl(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /** An HQL condition plus its parameters. All parameter names start with {@code ac}. */
    public record Condition(String hql, Map<String, Object> parameters) {

        public Condition {
            parameters = Map.copyOf(parameters);
        }

        public <Q extends Query> Q bind(Q query) {
            parameters.forEach(query::setParameter);
            return query;
        }

        /** Both conditions; parameters with the same name have the same value for the same viewer. */
        public Condition and(Condition other) {
            return combine("and", other);
        }

        public Condition or(Condition other) {
            return combine("or", other);
        }

        private Condition combine(String operator, Condition other) {
            Map<String, Object> merged = new HashMap<>(parameters);
            other.parameters.forEach((name, value) -> {
                Object previous = merged.putIfAbsent(name, value);
                if (previous != null && !previous.equals(value)) {
                    throw new IllegalArgumentException("conflicting parameter " + name);
                }
            });
            return new Condition("(" + hql + " " + operator + " " + other.hql + ")", merged);
        }
    }

    /** Condition that the viewer may read the content with the given HQL alias. */
    public Condition readable(Viewer viewer, String alias) {
        return permitted(viewer, alias, AclPermission.READ);
    }

    /** Condition that the viewer may edit the content with the given HQL alias. */
    public Condition writable(Viewer viewer, String alias) {
        return permitted(viewer, alias, AclPermission.WRITE);
    }

    /** Condition that the viewer may move the content with the given HQL alias to the trash. */
    public Condition deletable(Viewer viewer, String alias) {
        return permitted(viewer, alias, AclPermission.DELETE);
    }

    /** Condition that the viewer holds the given right on the content with the given HQL alias. */
    public Condition permitted(Viewer viewer, String alias, AclPermission level) {
        if (viewer.isAdmin()) {
            return new Condition("1 = 1", Map.of());
        }
        if (level == AclPermission.READ) {
            return readCondition(viewer, alias);
        }
        if (!viewer.isAuthenticated() || !viewer.role().isStaff()) {
            return new Condition("1 = 0", Map.of());
        }
        Map<String, Object> parameters = new HashMap<>();
        parameters.put("acUser", viewer.userId());
        String levelName = "ac" + level.name().charAt(0) + level.name().substring(1).toLowerCase();
        parameters.put(levelName, Arrays.stream(AclPermission.values()).filter(p -> p.includes(level)).toList());

        StringBuilder sourceGrants = new StringBuilder("exists (select 1 from ContentAcl acl where acl.contentId = src.id"
                + " and acl.permission in :" + levelName + " and (" + principal(viewer, parameters) + "))");
        if (viewer.role() == Role.EDITOR) {
            parameters.put("acEditor", EDITOR_VISIBILITIES);
            sourceGrants.insert(0, "src.visibility in :acEditor or ");
        }
        String hql = "(" + alias + ".authorId = :acUser or " + viaSource(alias, sourceGrants) + ")";
        if (viewer.role() == Role.CONTRIBUTOR) {
            parameters.put("acContributor", CONTRIBUTOR_STATUSES);
            hql = "(" + hql + " and " + alias + ".status in :acContributor)";
        }
        return new Condition(hql, parameters);
    }

    public boolean canRead(Viewer viewer, long contentId) {
        return can(viewer, contentId, AclPermission.READ);
    }

    public boolean canWrite(Viewer viewer, long contentId) {
        return can(viewer, contentId, AclPermission.WRITE);
    }

    public boolean canDelete(Viewer viewer, long contentId) {
        return can(viewer, contentId, AclPermission.DELETE);
    }

    /**
     * Whether the viewer may change visibility, ACL, inheritance and parent of the content: admins
     * and the owner only, so that neither editors nor ACL entries can pass on rights.
     */
    public boolean canManageAccess(Viewer viewer, Long authorId) {
        return viewer.isAdmin()
                || (viewer.isAuthenticated() && viewer.role().isStaff() && Objects.equals(viewer.userId(), authorId));
    }

    /** Whether the viewer's role may publish or schedule content they may write (SPEC §6.1). */
    public static boolean mayPublish(Viewer viewer) {
        return viewer.isAuthenticated()
                && (viewer.role() == Role.ADMIN || viewer.role() == Role.EDITOR || viewer.role() == Role.AUTHOR);
    }

    /** Visibility after resolving inheritance; empty for content in a parent cycle. */
    public Optional<Visibility> effectiveVisibility(long contentId) {
        return entityManager.createQuery("select src.visibility from ContentAccessSource s, Content src"
                        + " where s.contentId = :id and src.id = s.sourceId", Visibility.class)
                .setParameter("id", contentId)
                .getResultStream()
                .findFirst();
    }

    private boolean can(Viewer viewer, long contentId, AclPermission level) {
        Condition permitted = permitted(viewer, "c", level);
        Long count = permitted.bind(entityManager.createQuery(
                        "select count(c) from Content c where c.id = :id and " + permitted.hql(), Long.class))
                .setParameter("id", contentId)
                .getSingleResult();
        return count > 0;
    }

    private Condition readCondition(Viewer viewer, String alias) {
        Map<String, Object> parameters = new HashMap<>();
        parameters.put("acOpen", viewer.isAuthenticated()
                ? List.of(Visibility.PUBLIC, Visibility.MEMBERS)
                : List.of(Visibility.PUBLIC));

        StringBuilder sourceGrants = new StringBuilder("src.visibility in :acOpen");
        if (viewer.isAuthenticated()) {
            parameters.put("acUser", viewer.userId());
            sourceGrants.append(" or exists (select 1 from ContentAcl acl where acl.contentId = src.id and (")
                    .append(principal(viewer, parameters)).append("))");
        }
        String viaSource = viaSource(alias, sourceGrants);
        String hql = viewer.isAuthenticated()
                ? "(" + alias + ".authorId = :acUser or " + viaSource + ")"
                : viaSource;
        return new Condition(hql, parameters);
    }

    /** ACL entries of the viewer or one of their groups, as a condition on {@code acl}. */
    private static String principal(Viewer viewer, Map<String, Object> parameters) {
        parameters.put("acUserType", PrincipalType.USER);
        StringBuilder principal = new StringBuilder("(acl.principalType = :acUserType and acl.principalId = :acUser)");
        if (!viewer.groupIds().isEmpty()) {
            parameters.put("acGroupType", PrincipalType.GROUP);
            parameters.put("acGroups", List.copyOf(viewer.groupIds()));
            principal.append(" or (acl.principalType = :acGroupType and acl.principalId in :acGroups)");
        }
        return principal.toString();
    }

    /** The grants evaluated on the effective source {@code src} of the content. */
    private static String viaSource(String alias, CharSequence sourceGrants) {
        return "exists (select 1 from ContentAccessSource s, Content src"
                + " where s.contentId = " + alias + ".id and src.id = s.sourceId and (" + sourceGrants + "))";
    }
}

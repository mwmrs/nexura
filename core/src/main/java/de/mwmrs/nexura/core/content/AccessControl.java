package de.mwmrs.nexura.core.content;

import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.content.ContentAcl.PrincipalType;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The single place where read access to content is decided (SPEC §6).
 *
 * <p>{@link #readable} returns a query condition, so lists, pagination and counts are filtered
 * in the database. {@link #canRead} evaluates the very same condition for one item; there is no
 * second implementation of the rules that could drift apart.
 *
 * <p>Rules in order (§6.2): admins read everything; owners read their own content; ACL entries
 * of the user and their groups on the effective source grant read (for members only
 * {@code can_read}, for staff also write and delete); otherwise the visibility of the effective
 * source decides: {@code public} for all, {@code members} for signed-in users. Editors have no
 * extra read rights beyond that, since they cover exactly {@code public} and {@code members}.
 * The effective source is the content itself, or for pages with {@code acl_inherit} the nearest
 * ancestor without inheritance.
 */
@ApplicationScoped
public class AccessControl {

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
    }

    /** Condition that the viewer may read the content with the given HQL alias. */
    public Condition readable(Viewer viewer, String alias) {
        if (viewer.isAdmin()) {
            return new Condition("1 = 1", Map.of());
        }
        Map<String, Object> parameters = new HashMap<>();
        parameters.put("acOpen", viewer.isAuthenticated()
                ? List.of(Visibility.PUBLIC, Visibility.MEMBERS)
                : List.of(Visibility.PUBLIC));

        StringBuilder sourceGrants = new StringBuilder("src.visibility in :acOpen");
        if (viewer.isAuthenticated()) {
            parameters.put("acUser", viewer.userId());
            parameters.put("acUserType", PrincipalType.USER);
            StringBuilder principal = new StringBuilder(
                    "(acl.principalType = :acUserType and acl.principalId = :acUser)");
            if (!viewer.groupIds().isEmpty()) {
                parameters.put("acGroupType", PrincipalType.GROUP);
                parameters.put("acGroups", List.copyOf(viewer.groupIds()));
                principal.append(" or (acl.principalType = :acGroupType and acl.principalId in :acGroups)");
            }
            String right = viewer.role().isStaff()
                    ? "(acl.canRead = true or acl.canWrite = true or acl.canDelete = true)"
                    : "acl.canRead = true";
            sourceGrants.append(" or exists (select 1 from ContentAcl acl where acl.contentId = src.id and (")
                    .append(principal).append(") and ").append(right).append(")");
        }

        String viaSource = "exists (select 1 from ContentAccessSource s, Content src"
                + " where s.contentId = " + alias + ".id and src.id = s.sourceId and (" + sourceGrants + "))";
        String hql = viewer.isAuthenticated()
                ? "(" + alias + ".authorId = :acUser or " + viaSource + ")"
                : viaSource;
        return new Condition(hql, parameters);
    }

    public boolean canRead(Viewer viewer, long contentId) {
        Condition readable = readable(viewer, "c");
        Long count = readable.bind(entityManager.createQuery(
                        "select count(c) from Content c where c.id = :id and " + readable.hql(), Long.class))
                .setParameter("id", contentId)
                .getSingleResult();
        return count > 0;
    }

    /** Visibility after resolving inheritance; empty for content in a parent cycle. */
    public Optional<Visibility> effectiveVisibility(long contentId) {
        return entityManager.createQuery("select src.visibility from ContentAccessSource s, Content src"
                        + " where s.contentId = :id and src.id = s.sourceId", Visibility.class)
                .setParameter("id", contentId)
                .getResultStream()
                .findFirst();
    }
}

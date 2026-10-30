package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.content.ContentAcl.PrincipalType;
import de.mwmrs.nexura.core.user.AppUser;
import de.mwmrs.nexura.core.user.UserGroup;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.List;

/**
 * Lookup of users and groups for everyone from contributor up: owners manage the ACL of their
 * content (SPEC §6.2) and filter lists by author. It reveals only display names and group names,
 * never usernames or e-mail addresses; deactivated users are left out.
 */
@ApplicationScoped
public class PrincipalDirectory {

    public static final int LIMIT = 20;

    private final EntityManager entityManager;

    PrincipalDirectory(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /** Up to {@value #LIMIT} users and {@value #LIMIT} groups whose name contains the search, users first. */
    public List<Principal> search(Viewer viewer, String search, PrincipalType type) {
        if (!viewer.isAuthenticated() || !viewer.role().isStaff()) {
            throw new ActionForbiddenException("look up users and groups");
        }
        String like = Lists.likePattern(search);
        List<Principal> result = new ArrayList<>();
        if (type == null || type == PrincipalType.USER) {
            var users = entityManager.createQuery("from AppUser u where u.active = true"
                    + (like == null ? "" : " and lower(u.displayName) like :search escape '\\'")
                    + " order by lower(u.displayName), u.id", AppUser.class);
            if (like != null) {
                users.setParameter("search", like);
            }
            users.setMaxResults(LIMIT).getResultStream()
                    .map(u -> new Principal(PrincipalType.USER, u.id, u.displayName, u.role == Role.MEMBER))
                    .forEach(result::add);
        }
        if (type == null || type == PrincipalType.GROUP) {
            var groups = entityManager.createQuery("from UserGroup g"
                    + (like == null ? "" : " where lower(g.name) like :search escape '\\'")
                    + " order by lower(g.name), g.id", UserGroup.class);
            if (like != null) {
                groups.setParameter("search", like);
            }
            groups.setMaxResults(LIMIT).getResultStream()
                    .map(g -> new Principal(PrincipalType.GROUP, g.id, g.name, false))
                    .forEach(result::add);
        }
        return result;
    }
}

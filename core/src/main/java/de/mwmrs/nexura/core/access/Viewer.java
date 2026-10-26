package de.mwmrs.nexura.core.access;

import java.util.Objects;
import java.util.Set;

/**
 * Whoever makes the current request: anonymous, or a user with role and group memberships.
 * Every content query takes a viewer; there is no unchecked variant for the public site.
 */
public record Viewer(Long userId, Role role, String displayName, Set<Long> groupIds) {

    public static final Viewer ANONYMOUS = new Viewer(null, null, null, Set.of());

    public Viewer {
        groupIds = Set.copyOf(groupIds);
        if ((userId == null) != (role == null)) {
            throw new IllegalArgumentException("a viewer has both user ID and role, or neither");
        }
    }

    public static Viewer user(long userId, Role role, String displayName, Set<Long> groupIds) {
        return new Viewer(userId, Objects.requireNonNull(role), displayName, groupIds);
    }

    public boolean isAuthenticated() {
        return userId != null;
    }

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }
}

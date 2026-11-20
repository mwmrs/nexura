package de.mwmrs.nexura.importer.steps;

import de.mwmrs.nexura.core.access.Role;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/** WordPress roles to Nexura roles (SPEC §16.2, step 1). */
final class WpRoles {

    private static final Map<String, Role> ROLES = Map.of(
            "administrator", Role.ADMIN,
            "editor", Role.EDITOR,
            "author", Role.AUTHOR,
            "contributor", Role.CONTRIBUTOR,
            "subscriber", Role.MEMBER);

    private WpRoles() {
    }

    /** The highest known role, empty if none of the roles is known. */
    static Optional<Role> highest(Collection<String> wpRoles) {
        return wpRoles.stream().map(ROLES::get).filter(r -> r != null).min(Enum::compareTo);
    }

    static boolean known(String wpRole) {
        return ROLES.containsKey(wpRole);
    }
}

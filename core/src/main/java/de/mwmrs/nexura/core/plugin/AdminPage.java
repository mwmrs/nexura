package de.mwmrs.nexura.core.plugin;

import de.mwmrs.nexura.core.access.Role;
import java.util.Set;

/**
 * An admin page a plugin brings along (SPEC §12): the Svelte component
 * {@code plugins/<id>/admin/<component>.svelte}, built into the admin and shown at
 * {@code /admin/plugin/<id>/<path>} with a menu entry for the given roles. The backend checks
 * every request again; the roles only decide who sees the entry.
 *
 * @param tile optional component shown on the admin overview, or null
 */
public record AdminPage(String path, String title, String component, Set<Role> roles, String tile) {

    public AdminPage {
        roles = Set.copyOf(roles);
    }
}

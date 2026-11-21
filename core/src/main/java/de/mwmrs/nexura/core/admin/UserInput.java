package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.access.Role;
import java.util.UUID;

/**
 * The fields an admin edits; an update replaces all of them.
 *
 * @param photoMediaId public ID of the author photo, a public image; null removes it
 */
public record UserInput(String username, String email, String displayName, String slug, Role role, Boolean active,
        UUID photoMediaId) {
}

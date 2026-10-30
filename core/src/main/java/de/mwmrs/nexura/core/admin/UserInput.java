package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.access.Role;

/** The fields an admin edits; an update replaces all of them. */
public record UserInput(String username, String email, String displayName, String slug, Role role, Boolean active) {
}

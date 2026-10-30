package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.access.Role;

/**
 * A new account (SPEC §13.1): created without password and invited by e-mail. The username is
 * derived from the address; the display name defaults to the username.
 */
public record InviteInput(String email, String displayName, Role role) {
}

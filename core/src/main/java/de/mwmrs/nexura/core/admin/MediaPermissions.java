package de.mwmrs.nexura.core.admin;

/**
 * What the viewer may do with a medium, so that the admin can hide what is not allowed.
 * {@code aiAllowed}: may allow or forbid AI processing (admins and editors, images only).
 */
public record MediaPermissions(boolean write, boolean delete, boolean aiAllowed) {
}

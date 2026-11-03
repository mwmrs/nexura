package de.mwmrs.nexura.core.admin;

/** What the viewer may do with a medium, so that the admin can hide what is not allowed. */
public record MediaPermissions(boolean write, boolean delete) {
}

package de.mwmrs.nexura.core.editing;

/** What the viewer may do with a content item, so that the admin can hide what is not allowed. */
public record Permissions(boolean write, boolean delete, boolean publish, boolean manageAccess) {
}

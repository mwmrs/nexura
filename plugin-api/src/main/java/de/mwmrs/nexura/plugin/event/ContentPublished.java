package de.mwmrs.nexura.plugin.event;

/**
 * A post or page became published: saved as published, or a scheduled item whose time has come.
 *
 * @param type {@code post} or {@code page}
 */
public record ContentPublished(long id, String type) {
}

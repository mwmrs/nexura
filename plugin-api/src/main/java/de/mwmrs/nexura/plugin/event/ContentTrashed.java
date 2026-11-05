package de.mwmrs.nexura.plugin.event;

/** A post or page was moved to the trash. */
public record ContentTrashed(long id, String type) {
}

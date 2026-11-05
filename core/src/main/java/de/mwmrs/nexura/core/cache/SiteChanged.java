package de.mwmrs.nexura.core.cache;

/**
 * Fired (as a CDI event) by every change that can affect what an anonymous visitor sees on the
 * public website: content, terms, menus, media, users, the active theme. The {@link RenderCache}
 * empties itself once the transaction has committed.
 *
 * @param reason what changed, for the debug log only
 */
public record SiteChanged(String reason) {
}

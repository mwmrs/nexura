package de.mwmrs.nexura.plugin;

/**
 * A signed-in user as plugins see them (SPEC §12): no e-mail address, no username.
 *
 * @param displayName the name shown on the site
 * @param role        {@code admin}, {@code editor}, {@code author}, {@code contributor} or {@code member}
 */
public record PluginUser(long id, String displayName, String role) {
}

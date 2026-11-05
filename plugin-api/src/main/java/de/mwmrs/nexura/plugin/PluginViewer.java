package de.mwmrs.nexura.plugin;

/**
 * The person looking at a page, without personal data.
 *
 * @param role null for guests, otherwise {@code admin}, {@code editor}, {@code author},
 *             {@code contributor} or {@code member}
 */
public record PluginViewer(boolean signedIn, String role) {

    public static final PluginViewer GUEST = new PluginViewer(false, null);
}

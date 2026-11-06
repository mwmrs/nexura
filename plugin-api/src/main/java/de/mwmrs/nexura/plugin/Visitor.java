package de.mwmrs.nexura.plugin;

import java.util.Optional;

/**
 * Whoever makes the current HTTP request (SPEC §12). Use it only while a request is handled: in
 * endpoints, and in a {@link TemplateDataContributor} only when {@code page.viewer().signedIn()},
 * because pages for guests are cached and must not depend on the visitor.
 */
public interface Visitor {

    /** The signed-in user; empty for guests and for sessions waiting for a login step. */
    Optional<PluginUser> user();

    /**
     * A salted hash of the client IP that changes every day (SPEC §2.2); null if unknown.
     * Plugins never see the IP itself.
     */
    String ipHash();
}

package de.mwmrs.nexura.plugin.content;

import java.util.Optional;

/**
 * Reads content with the permissions of the current visitor (SPEC §6, §12). Plugins load content
 * only through this service, never with their own SQL.
 */
public interface ContentAccess {

    /**
     * The post or page if it is live and the current visitor may read it. Empty otherwise: missing,
     * not live, restricted and members content for guests are indistinguishable.
     */
    Optional<ContentInfo> readable(long id);
}

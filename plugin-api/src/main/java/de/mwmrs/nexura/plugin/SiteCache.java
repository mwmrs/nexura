package de.mwmrs.nexura.plugin;

/**
 * Pages for guests are cached (SPEC §8.3). A plugin that changes what guests see, e.g. by
 * publishing a comment, announces it here. The cache empties itself once the surrounding
 * transaction has committed (at once without a transaction) and stays as it is on rollback.
 */
public interface SiteCache {

    /** @param reason what changed, for the debug log only */
    void changed(String reason);
}

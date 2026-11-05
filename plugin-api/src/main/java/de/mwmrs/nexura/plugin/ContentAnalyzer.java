package de.mwmrs.nexura.plugin;

import java.util.Map;

/**
 * Computes data from a post or page when it is saved (SPEC §12), e.g. its word count. The
 * application stores the result with the content, only for this plugin, and hands it back to
 * {@link ContentDataContributor} and {@link ContentRenderFilter} as {@link ContentRef#data()}.
 *
 * <p>Runs inside the save, so it must be quick and pure: no database access, no I/O. Values
 * are strings, numbers, booleans, or lists and maps of them. Content saved while the plugin was
 * disabled, or analyzed by an older {@link #version()}, is analyzed again in the background.
 */
public interface ContentAnalyzer {

    /** Raise when the result changes for the same text; stored data of other versions is recomputed. */
    default int version() {
        return 1;
    }

    Map<String, Object> analyze(ContentSnapshot content);
}

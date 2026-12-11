package de.mwmrs.nexura.plugins.liveblog;

import io.quarkus.qute.TemplateData;
import java.util.List;

/**
 * Template data {@code liveblog}: the entries of a liveblog, newest first.
 *
 * @param closed whether the liveblog is closed (no new entries)
 * @param count  number of entries
 * @param stream the live stream for signed-in visitors while the liveblog is open; null otherwise
 */
@TemplateData
public record LiveblogView(boolean closed, int count, List<EntryView> entries, StreamView stream) {
}

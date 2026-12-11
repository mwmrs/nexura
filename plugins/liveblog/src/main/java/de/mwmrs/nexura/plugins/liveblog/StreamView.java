package de.mwmrs.nexura.plugins.liveblog;

import io.quarkus.qute.TemplateData;

/**
 * The live stream of a liveblog (Server-Sent Events) for theme scripts.
 *
 * @param url   the stream's address, e.g. {@code /api/v1/plugins/liveblog/streams/12}
 * @param after the change number the page shows; the script passes it as {@code ?after=}, so the
 *              stream sends only what came later
 */
@TemplateData
public record StreamView(String url, long after) {
}

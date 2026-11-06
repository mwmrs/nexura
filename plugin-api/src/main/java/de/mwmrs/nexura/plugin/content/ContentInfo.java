package de.mwmrs.nexura.plugin.content;

/**
 * A live post or page that the current visitor may read.
 *
 * @param type            {@code post} or {@code page}
 * @param url             the site-relative permalink, e.g. {@code /2026/11/hello}
 * @param commentsEnabled the per-content switch {@code comments_enabled} (SPEC §5.2)
 */
public record ContentInfo(long id, String type, String title, String url, boolean commentsEnabled) {
}

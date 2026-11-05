package de.mwmrs.nexura.plugin;

/**
 * The text of a post or page as it is about to be saved, for {@link ContentAnalyzer}.
 *
 * @param id        null while the content is being created
 * @param type      {@code post} or {@code page}
 * @param plainText the body as plain text: block text separated by line breaks, no markup
 */
public record ContentSnapshot(Long id, String type, String title, String excerpt, String plainText) {
}

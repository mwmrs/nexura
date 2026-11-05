package de.mwmrs.nexura.plugin.event;

/**
 * A post or page was created or saved through the editor.
 *
 * @param type   {@code post} or {@code page}
 * @param status {@code draft}, {@code pending}, {@code scheduled} or {@code published}
 */
public record ContentSaved(long id, String type, String status, boolean created) {
}

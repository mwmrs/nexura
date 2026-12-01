package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.media.MediaVisibility;

/**
 * Announces an audio or video file that is uploaded in parts. {@code filename} is only kept for
 * display. Without a visibility the medium gets the default one.
 */
public record UploadStart(String filename, Long sizeBytes, String caption, MediaVisibility visibility) {
}

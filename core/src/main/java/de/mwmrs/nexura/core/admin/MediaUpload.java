package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.media.MediaVisibility;

/**
 * An uploaded file with its first metadata. {@code filename} is only kept for display; the type
 * comes from the content. Without a visibility the medium is public.
 */
public record MediaUpload(byte[] data, String filename, String alt, String caption, MediaVisibility visibility) {
}

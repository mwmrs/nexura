package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.media.MediaKind;
import de.mwmrs.nexura.core.media.MediaVisibility;

/**
 * What the media library shows (SPEC §14); every part is optional. {@code search} looks in file
 * name, alt text and caption; {@code altMissing} finds media without alt text, {@code stock} file
 * names of photo agencies (#101).
 */
public record MediaFilter(MediaKind kind, MediaVisibility visibility, String search, Boolean aiAllowed,
        Boolean altAi, Boolean altMissing, Boolean stock) {

    public static final MediaFilter NONE = new MediaFilter(null, null, null, null, null, null, null);
}

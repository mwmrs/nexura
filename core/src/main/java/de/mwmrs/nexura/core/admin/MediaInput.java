package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.media.MediaVisibility;

/** Alt text, caption and visibility of a medium; omitted texts are cleared, the visibility is required. */
public record MediaInput(String alt, String caption, MediaVisibility visibility) {
}

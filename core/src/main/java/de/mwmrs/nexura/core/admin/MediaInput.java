package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.media.MediaVisibility;

/**
 * Alt text, caption and visibility of a medium; omitted texts are cleared, the visibility is
 * required. {@code altAi}: the alt text is an AI suggestion taken over unchanged (#101); it counts
 * only from admins for images with AI processing allowed and is ignored otherwise.
 */
public record MediaInput(String alt, String caption, MediaVisibility visibility, Boolean altAi) {
}

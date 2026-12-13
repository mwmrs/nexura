package de.mwmrs.nexura.core.admin;

import java.util.UUID;

/** The icon of the website (favicon); {@code mediaId} is the public ID of the image, null for none. */
public record SiteIcon(UUID mediaId) {
}

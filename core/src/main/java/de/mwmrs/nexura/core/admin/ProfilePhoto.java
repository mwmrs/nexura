package de.mwmrs.nexura.core.admin;

import java.util.UUID;

/** The own author photo; {@code mediaId} is the public ID of the image, null for none. */
public record ProfilePhoto(UUID mediaId) {
}

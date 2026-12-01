package de.mwmrs.nexura.core.media;

import java.util.Map;
import java.util.UUID;

/** The existing media of a document by public ID and kind, for rendering. */
public record DocumentMedia(Map<UUID, ImageView> images, Map<UUID, PlayerView> audio, Map<UUID, PlayerView> video) {

    static final DocumentMedia NONE = new DocumentMedia(Map.of(), Map.of(), Map.of());
}

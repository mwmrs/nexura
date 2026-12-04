package de.mwmrs.nexura.core.admin;

import java.util.List;
import java.util.UUID;

/**
 * Allows or forbids sending images to the AI provider (#101): either for the media in {@code ids}
 * (at most 500) or, with {@code all}, for every image matching the library filter.
 */
public record AiAllowedInput(Boolean allowed, List<UUID> ids, Boolean all) {
}

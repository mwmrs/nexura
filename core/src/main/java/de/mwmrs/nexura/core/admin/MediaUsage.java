package de.mwmrs.nexura.core.admin;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * The content that refers to a medium (blocks and featured image), last changed first. Only items
 * the viewer may see in the admin are listed, at most {@link MediaManager#MAX_USAGE}; {@code total}
 * counts all of those, {@code hidden} the references from content the viewer may not see.
 * {@code photoUsers} counts the users with the medium as author photo; {@code siteIcon} tells
 * whether it is the icon of the website.
 */
public record MediaUsage(@NotNull List<MediaUse> items, @NotNull Long total, @NotNull Long hidden,
        @NotNull Long photoUsers, @NotNull Boolean siteIcon) {
}

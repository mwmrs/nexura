package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.content.ContentStatus;
import de.mwmrs.nexura.core.content.ContentType;
import jakarta.validation.constraints.NotNull;

/** A content item that refers to a medium; {@code featured} when it is the item's featured image. */
public record MediaUse(@NotNull Long id, @NotNull ContentType type, @NotNull ContentStatus status,
        @NotNull String title, @NotNull Boolean featured) {
}

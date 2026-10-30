package de.mwmrs.nexura.core.editing;

import de.mwmrs.nexura.core.content.ContentStatus;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.content.Visibility;
import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;

/** A row of the admin content list. */
public record ContentSummary(
        @NotNull Long id,
        @NotNull ContentType type,
        @NotNull ContentStatus status,
        @NotNull Visibility visibility,
        @NotNull String title,
        @NotNull String slug,
        @NotNull Long authorId,
        String authorName,
        Long parentId,
        OffsetDateTime publishedAt,
        @NotNull OffsetDateTime updatedAt,
        @NotNull Long version,
        @NotNull Permissions permissions) {
}

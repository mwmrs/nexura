package de.mwmrs.nexura.core.editing;

import com.fasterxml.jackson.databind.JsonNode;
import de.mwmrs.nexura.core.content.ContentFormat;
import de.mwmrs.nexura.core.content.ContentStatus;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.content.Visibility;
import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * A content item for the editor. {@code version} is also sent as {@code ETag}.
 *
 * @param legacyBody whether the item still has imported HTML (SPEC §7.3) that the editor cannot show
 */
public record ContentDetail(
        @NotNull Long id,
        @NotNull ContentType type,
        @NotNull ContentStatus status,
        @NotNull Visibility visibility,
        @NotNull Boolean aclInherit,
        @NotNull String title,
        @NotNull String slug,
        String excerpt,
        JsonNode body,
        @NotNull Boolean legacyBody,
        @NotNull Long authorId,
        String authorName,
        Long parentId,
        @NotNull Integer menuOrder,
        String layout,
        ContentFormat format,
        @NotNull Boolean commentsEnabled,
        @NotNull Seo seo,
        UUID featuredMediaId,
        OffsetDateTime publishedAt,
        @NotNull OffsetDateTime createdAt,
        @NotNull OffsetDateTime updatedAt,
        @NotNull List<Long> termIds,
        @NotNull Long version,
        @NotNull Permissions permissions) {
}

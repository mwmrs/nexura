package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.media.MediaFormat;
import de.mwmrs.nexura.core.media.MediaVisibility;
import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * A medium for the admin. {@code id} is the public ID that blocks refer to; {@code version}
 * is also sent as {@code ETag}. Width and height are those after rotation; other media have none.
 * {@code url} delivers the file, {@code thumbnailUrl} a small preview (images only).
 * {@code aiAllowed}: the image may be sent to the AI provider; {@code altAi}: the alt text is an
 * unchanged AI suggestion (#101).
 */
public record MediaDetail(
        @NotNull UUID id,
        @NotNull String filename,
        @NotNull MediaFormat mimeType,
        @NotNull Long sizeBytes,
        @NotNull String url,
        String thumbnailUrl,
        Integer width,
        Integer height,
        String alt,
        String caption,
        @NotNull Boolean aiAllowed,
        @NotNull Boolean altAi,
        @NotNull MediaVisibility visibility,
        Long uploadedBy,
        String uploaderName,
        @NotNull OffsetDateTime createdAt,
        @NotNull OffsetDateTime updatedAt,
        @NotNull Long version,
        @NotNull MediaPermissions permissions) {
}

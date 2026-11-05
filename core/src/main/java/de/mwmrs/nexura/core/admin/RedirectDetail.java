package de.mwmrs.nexura.core.admin;

import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;

/**
 * A redirect for the admin. {@code version} is also sent as {@code ETag}.
 *
 * @param targetPath null for 410 Gone
 * @param hits how often the redirect was followed
 */
public record RedirectDetail(@NotNull Long id, @NotNull String sourcePath, String targetPath,
        @NotNull Integer statusCode, @NotNull Long hits, @NotNull OffsetDateTime createdAt, @NotNull Long version) {
}

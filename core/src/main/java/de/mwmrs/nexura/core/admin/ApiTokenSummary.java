package de.mwmrs.nexura.core.admin;

import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;

/** An API token of a user, without the secret (SPEC §13.6). */
public record ApiTokenSummary(@NotNull Long id, @NotNull String name, @NotNull OffsetDateTime createdAt,
        @NotNull OffsetDateTime expiresAt, OffsetDateTime lastUsedAt) {
}

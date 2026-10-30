package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.access.Role;
import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;

/**
 * A row of the user list.
 *
 * @param invitationPending the account has no password yet
 * @param lockedUntil end of a temporary lock after failed logins; null if not locked
 */
public record UserSummary(@NotNull Long id, @NotNull String username, @NotNull String email,
        @NotNull String displayName, @NotNull String slug, @NotNull Role role, @NotNull Boolean active,
        @NotNull Boolean totpEnabled, @NotNull Boolean invitationPending, OffsetDateTime lockedUntil,
        OffsetDateTime lastLoginAt, @NotNull OffsetDateTime createdAt, @NotNull Long version) {
}

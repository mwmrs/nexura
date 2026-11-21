package de.mwmrs.nexura.core.admin;

import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;

/**
 * A user for the admin with groups and active sessions. {@code user.version} is also sent as {@code ETag}.
 *
 * @param photoMediaId public ID of the author photo, null for none
 */
public record UserDetail(@NotNull UserSummary user, @NotNull List<GroupRef> groups, @NotNull Integer activeSessions,
        UUID photoMediaId) {
}

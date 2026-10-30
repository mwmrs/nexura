package de.mwmrs.nexura.core.admin;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/** A user for the admin with groups and active sessions. {@code user.version} is also sent as {@code ETag}. */
public record UserDetail(@NotNull UserSummary user, @NotNull List<GroupRef> groups, @NotNull Integer activeSessions) {
}

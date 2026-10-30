package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.access.Role;
import jakarta.validation.constraints.NotNull;

public record GroupMember(@NotNull Long id, @NotNull String username, @NotNull String displayName,
        @NotNull Role role, @NotNull Boolean active) {
}

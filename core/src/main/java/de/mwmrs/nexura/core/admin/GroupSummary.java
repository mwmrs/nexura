package de.mwmrs.nexura.core.admin;

import jakarta.validation.constraints.NotNull;

/** A row of the group list. */
public record GroupSummary(@NotNull Long id, @NotNull String name, String description, @NotNull Long members,
        @NotNull Long version) {
}

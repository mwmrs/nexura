package de.mwmrs.nexura.core.admin;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/** One page of users, ordered by display name, with the total number of matches. {@code page} starts at 1. */
public record UserList(@NotNull List<UserSummary> items, @NotNull Long total, @NotNull Integer page,
        @NotNull Integer size) {
}

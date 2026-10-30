package de.mwmrs.nexura.core.admin;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/** One page of groups, ordered by name, with the total number of matches. {@code page} starts at 1. */
public record GroupList(@NotNull List<GroupSummary> items, @NotNull Long total, @NotNull Integer page,
        @NotNull Integer size) {
}

package de.mwmrs.nexura.core.editing;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/** One page of the content list with the total number of matches. {@code page} starts at 1. */
public record ContentList(@NotNull List<ContentSummary> items, @NotNull Long total, @NotNull Integer page,
        @NotNull Integer size) {
}

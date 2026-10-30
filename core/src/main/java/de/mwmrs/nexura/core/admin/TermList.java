package de.mwmrs.nexura.core.admin;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/** One page of terms, ordered by name, with the total number of matches. {@code page} starts at 1. */
public record TermList(@NotNull List<TermDetail> items, @NotNull Long total, @NotNull Integer page,
        @NotNull Integer size) {
}

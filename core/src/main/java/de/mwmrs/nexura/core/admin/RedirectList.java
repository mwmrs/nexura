package de.mwmrs.nexura.core.admin;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/** One page of redirects, ordered by source path, with the total number of matches. {@code page} starts at 1. */
public record RedirectList(@NotNull List<RedirectDetail> items, @NotNull Long total, @NotNull Integer page,
        @NotNull Integer size) {
}

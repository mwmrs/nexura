package de.mwmrs.nexura.core.admin;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/** One page of media, newest first, with the total number of matches. {@code page} starts at 1. */
public record MediaList(@NotNull List<MediaDetail> items, @NotNull Long total, @NotNull Integer page,
        @NotNull Integer size) {
}

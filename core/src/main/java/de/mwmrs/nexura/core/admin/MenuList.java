package de.mwmrs.nexura.core.admin;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/** One page of menus, ordered by name, with the total number. {@code page} starts at 1. */
public record MenuList(@NotNull List<MenuSummary> items, @NotNull Long total, @NotNull Integer page,
        @NotNull Integer size) {
}

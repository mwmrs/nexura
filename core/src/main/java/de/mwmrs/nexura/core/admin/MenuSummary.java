package de.mwmrs.nexura.core.admin;

import jakarta.validation.constraints.NotNull;

/** A menu in the admin list. */
public record MenuSummary(@NotNull Long id, @NotNull String name, String location, @NotNull Long items,
        @NotNull Long version) {
}

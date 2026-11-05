package de.mwmrs.nexura.core.admin;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/** A menu with its item tree for the admin. {@code version} is also sent as {@code ETag}. */
public record MenuDetail(@NotNull Long id, @NotNull String name, String location, @NotNull List<MenuItemDetail> items,
        @NotNull Long version) {
}

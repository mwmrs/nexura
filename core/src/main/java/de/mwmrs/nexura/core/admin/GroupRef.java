package de.mwmrs.nexura.core.admin;

import jakarta.validation.constraints.NotNull;

public record GroupRef(@NotNull Long id, @NotNull String name) {
}

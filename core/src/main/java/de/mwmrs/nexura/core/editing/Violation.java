package de.mwmrs.nexura.core.editing;

import jakarta.validation.constraints.NotNull;

/** One rejected input field. Messages describe the rule, never internal state. */
public record Violation(@NotNull String field, @NotNull String message) {
}

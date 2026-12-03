package de.mwmrs.nexura.core.admin;

import jakarta.validation.constraints.NotNull;

/** A newly issued API token; {@code token} is shown this once and never stored in plain text. */
public record ApiTokenCreated(@NotNull String token, @NotNull ApiTokenSummary summary) {
}

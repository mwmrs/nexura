package de.mwmrs.nexura.core.admin;

import jakarta.validation.constraints.NotNull;

/** An AI suggestion for the alt text (#101); nothing is saved until the admin takes it over. */
public record AltSuggestion(@NotNull String alt) {
}

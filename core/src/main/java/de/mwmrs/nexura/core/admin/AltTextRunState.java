package de.mwmrs.nexura.core.admin;

import jakarta.validation.constraints.NotNull;

/**
 * What the run page shows (#101): whether the AI is configured, how many images still lack a text
 * and may be sent, and the open or last run ({@code null} before the first).
 */
public record AltTextRunState(@NotNull Boolean configured, @NotNull Long candidates, AltTextRun run) {
}

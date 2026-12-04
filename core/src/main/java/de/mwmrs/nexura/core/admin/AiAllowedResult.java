package de.mwmrs.nexura.core.admin;

import jakarta.validation.constraints.NotNull;

/** How many images now have the requested setting and did not have it before. */
public record AiAllowedResult(@NotNull Long changed) {
}

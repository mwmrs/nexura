package de.mwmrs.nexura.core.editing;

import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;

/** A preview address ({@code /preview/{token}}) and when it stops working. */
public record PreviewLink(@NotNull String url, @NotNull OffsetDateTime expiresAt) {
}

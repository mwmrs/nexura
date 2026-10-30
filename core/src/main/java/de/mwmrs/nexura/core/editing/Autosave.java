package de.mwmrs.nexura.core.editing;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;

/** The user's autosaved state of a content item. */
public record Autosave(@NotNull String title, String excerpt, JsonNode body, @NotNull OffsetDateTime updatedAt) {
}

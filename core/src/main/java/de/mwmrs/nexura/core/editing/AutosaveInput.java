package de.mwmrs.nexura.core.editing;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotNull;

/** The intermediate editor state that autosave keeps (SPEC §5.2). */
public record AutosaveInput(@NotNull String title, String excerpt, JsonNode body) {
}

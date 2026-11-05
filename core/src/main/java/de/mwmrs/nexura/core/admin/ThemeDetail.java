package de.mwmrs.nexura.core.admin;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Map;

/**
 * A theme for the admin (SPEC §10.4). {@code version} is the version of the saved settings,
 * also sent as {@code ETag}; {@code themeVersion} is the theme's own and missing for an invalid
 * theme.
 *
 * @param builtIn        true for themes that ship with the application, false for installed ones
 * @param errors         why the theme cannot be used; empty for a valid theme
 * @param settings       the current settings, defaults applied; empty for an invalid theme
 * @param settingsSchema the schema of the settings (JSON Schema subset), for the form
 */
public record ThemeDetail(@NotNull String name, @NotNull String title, String themeVersion,
        @NotNull Boolean builtIn, @NotNull Boolean active, @NotNull List<String> errors,
        @NotNull Map<String, Object> settings, @NotNull JsonNode settingsSchema, @NotNull Long version) {
}

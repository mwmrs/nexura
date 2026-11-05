package de.mwmrs.nexura.core.admin;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotNull;
import java.util.Map;

/**
 * An installed plugin for the admin (SPEC §12). {@code version} is the version of the stored
 * state, also sent as {@code ETag}; {@code pluginVersion} is the plugin's own.
 *
 * @param settings       the current settings, defaults applied
 * @param settingsSchema the schema of the settings (JSON Schema subset), for the form
 */
public record PluginDetail(@NotNull String id, @NotNull String name, @NotNull String pluginVersion,
        String description, @NotNull Boolean enabled, @NotNull Map<String, Object> settings,
        @NotNull JsonNode settingsSchema, @NotNull Long version) {
}

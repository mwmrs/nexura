package de.mwmrs.nexura.core.plugin;

import jakarta.validation.constraints.NotNull;

/**
 * An admin page of an enabled plugin as the admin sees it in {@code GET /api/v1/auth/me}: the menu
 * entry and the component to load (SPEC §12).
 *
 * @param tile component for the overview, or null
 */
public record PluginPage(@NotNull String plugin, @NotNull String path, @NotNull String title,
        @NotNull String component, String tile) {
}

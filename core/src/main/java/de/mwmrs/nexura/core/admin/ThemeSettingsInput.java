package de.mwmrs.nexura.core.admin;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * The settings of a theme as saved in the admin.
 *
 * @param settings validated against the theme's schema; missing ones get their default
 */
public record ThemeSettingsInput(JsonNode settings) {
}

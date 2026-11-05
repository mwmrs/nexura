package de.mwmrs.nexura.core.admin;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * The state of a plugin as saved in the admin; both fields are always sent.
 *
 * @param settings the settings, validated against the plugin's schema; missing ones get their default
 */
public record PluginInput(Boolean enabled, JsonNode settings) {
}

package de.mwmrs.nexura.core.plugin;

/**
 * Fired (as a CDI event) when a plugin was enabled, disabled or got new settings. After commit
 * the states are reloaded, the template cache is cleared and, for a plugin that has just been
 * enabled, the data of its analyzer is recomputed.
 */
public record PluginsChanged(String pluginId, boolean justEnabled) {
}

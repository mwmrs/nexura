package de.mwmrs.nexura.plugin;

import java.util.Map;

/**
 * The settings of a plugin as saved in the admin, validated against the schema in the
 * descriptor and with its defaults applied. Inject it to read them.
 */
public interface PluginSettings {

    Map<String, Object> of(String pluginId);
}

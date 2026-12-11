package de.mwmrs.nexura.plugins.liveblog;

import de.mwmrs.nexura.plugin.PluginSettings;
import java.util.Map;

/** Constants and settings of the plugin. */
final class Liveblog {

    static final String ID = "liveblog";
    /** The content format whose posts have a liveblog (SPEC §5.2). */
    static final String FORMAT = "liveblog";
    static final String API = "/api/v1/plugins/liveblog/blogs";

    /** The plugin settings from the descriptor, with defaults applied. */
    record Settings(int maxEntryLength) {

        static Settings of(PluginSettings settings) {
            Map<String, Object> values = settings.of(ID);
            return new Settings(values.get("maxEntryLength") instanceof Number value ? value.intValue() : 5000);
        }
    }

    private Liveblog() {
    }
}

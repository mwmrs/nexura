package de.mwmrs.nexura.plugins.liveblog;

import de.mwmrs.nexura.plugin.PluginSettings;
import java.util.Map;

/** Constants and settings of the plugin. */
final class Liveblog {

    static final String ID = "liveblog";
    /** The content format whose posts have a liveblog (SPEC §5.2). */
    static final String FORMAT = "liveblog";
    static final String API = "/api/v1/plugins/liveblog/blogs";
    static final String STREAMS = "/api/v1/plugins/liveblog/streams";

    /** The plugin settings from the descriptor, with defaults applied. */
    record Settings(int maxEntryLength, int maxStreams, int maxStreamsPerUser) {

        static Settings of(PluginSettings settings) {
            Map<String, Object> values = settings.of(ID);
            return new Settings(integer(values, "maxEntryLength", 5000), integer(values, "maxStreams", 200),
                    integer(values, "maxStreamsPerUser", 4));
        }

        private static int integer(Map<String, Object> values, String key, int fallback) {
            return values.get(key) instanceof Number value ? value.intValue() : fallback;
        }
    }

    private Liveblog() {
    }
}

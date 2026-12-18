package de.mwmrs.nexura.plugins.liveblog;

import de.mwmrs.nexura.plugin.PluginSettings;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Constants and settings of the plugin. */
final class Liveblog {

    static final String ID = "liveblog";
    /** The content format whose posts have a liveblog (SPEC §5.2). */
    static final String FORMAT = "liveblog";
    static final String API = "/api/v1/plugins/liveblog/blogs";
    static final String STREAMS = "/api/v1/plugins/liveblog/streams";
    /** Most characters of a label (column {@code label}). */
    static final int LABEL_LENGTH = 40;
    /** Most characters of a title (column {@code title}). */
    static final int TITLE_LENGTH = 200;

    /**
     * The plugin settings from the descriptor, with defaults applied.
     *
     * @param labels          the labels to choose from when posting, in the order of the setting
     * @param highlightLabels the labels whose entries form "Das Wichtigste in Kürze"; they may be
     *                        chosen too, even when {@code labels} lacks them
     * @param highlightCount  how many entries that box shows; 0 hides it
     */
    record Settings(int maxEntryLength, int maxStreams, int maxStreamsPerUser, List<String> labels,
            List<String> highlightLabels, int highlightCount) {

        static Settings of(PluginSettings settings) {
            Map<String, Object> values = settings.of(ID);
            return new Settings(integer(values, "maxEntryLength", 5000), integer(values, "maxStreams", 200),
                    integer(values, "maxStreamsPerUser", 4),
                    labels(values.get("labels") instanceof String s ? s : "Eilmeldung, Wichtig, Update"),
                    labels(values.get("highlightLabels") instanceof String s ? s : "Eilmeldung, Wichtig"),
                    integer(values, "highlightCount", 5));
        }

        /** Every label that may be chosen: {@code labels}, then the highlighted ones it lacks. */
        List<String> choices() {
            Set<String> all = new LinkedHashSet<>(labels);
            all.addAll(highlightLabels);
            return List.copyOf(all);
        }

        boolean highlighted(String label) {
            return label != null && highlightLabels.contains(label);
        }

        /** The labels of a comma-separated list: stripped, without empty, overlong or repeated ones. */
        static List<String> labels(String list) {
            Set<String> labels = new LinkedHashSet<>();
            for (String label : list.split(",")) {
                String name = label.strip();
                if (!name.isEmpty() && name.codePointCount(0, name.length()) <= LABEL_LENGTH) {
                    labels.add(name);
                }
            }
            return List.copyOf(new ArrayList<>(labels));
        }

        private static int integer(Map<String, Object> values, String key, int fallback) {
            return values.get(key) instanceof Number value ? value.intValue() : fallback;
        }
    }

    private Liveblog() {
    }
}

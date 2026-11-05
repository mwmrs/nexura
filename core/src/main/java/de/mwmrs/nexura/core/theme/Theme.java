package de.mwmrs.nexura.core.theme;

import de.mwmrs.nexura.core.schema.SettingsSchema;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A loaded and validated theme (SPEC §10.3).
 *
 * @param layouts    layout variants per content type ({@code post}, {@code page}) → name → label
 * @param widgets    widget instances per region, in order
 * @param settings   the theme settings, validated against {@code settingsSchema}, defaults applied
 * @param stylesheet path of the built stylesheet below {@code assets/}, e.g. {@code css/theme.1a2b3c.css}
 */
public record Theme(
        String name,
        String title,
        String version,
        Map<String, String> menuLocations,
        Map<String, String> regions,
        Map<String, Map<String, String>> layouts,
        Map<String, List<WidgetInstance>> widgets,
        Map<String, Object> settings,
        SettingsSchema settingsSchema,
        String stylesheet,
        ThemeFiles files) {

    /** The same theme with other settings, which the caller has validated against the schema. */
    public Theme withSettings(Map<String, Object> values) {
        return new Theme(name, title, version, menuLocations, regions, layouts, widgets, Map.copyOf(values),
                settingsSchema, stylesheet, files);
    }

    public Set<String> layoutsFor(String contentType) {
        return layouts.getOrDefault(contentType, Map.of()).keySet();
    }

    public boolean hasTemplate(String name) {
        return files.exists("templates/" + name + ".html");
    }
}

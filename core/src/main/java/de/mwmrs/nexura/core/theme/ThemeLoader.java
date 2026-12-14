package de.mwmrs.nexura.core.theme;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.mwmrs.nexura.core.schema.SettingsSchema;
import de.mwmrs.nexura.core.widget.Display;
import de.mwmrs.nexura.core.widget.ThemeFacts;
import de.mwmrs.nexura.core.widget.WidgetType;
import de.mwmrs.nexura.core.widget.WidgetTypes;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Reads and validates {@code theme.json} (SPEC §10.3). Any error, including invalid widget
 * presets, makes loading fail; the application then refuses to start (SPEC §10.6).
 */
final class ThemeLoader {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern NAME = ThemeCatalog.NAME;
    private static final SettingsSchema NO_SETTINGS = SettingsSchema.of(JSON.createObjectNode()
            .put("type", "object").put("additionalProperties", false));
    /** Style names end up in CSS class names. */
    private static final Pattern STYLE = Pattern.compile("^[a-z][a-z0-9-]{0,39}$");
    private static final Pattern VERSION = Pattern.compile("^[0-9A-Za-z.+-]{1,40}$");

    private ThemeLoader() {
    }

    static Theme load(String name, ThemeFiles files, WidgetTypes widgetTypes) {
        try {
            return read(name, files, widgetTypes);
        } catch (IllegalArgumentException | UncheckedIOException e) {
            // Unreadable, oversized or malformed files.
            throw new ThemeException(name, List.of(String.valueOf(e.getMessage())));
        }
    }

    private static Theme read(String name, ThemeFiles files, WidgetTypes widgetTypes) {
        List<String> errors = new ArrayList<>();
        JsonNode json = files.read("theme.json")
                .map(ThemeLoader::parse)
                .orElseThrow(() -> new ThemeException(name, List.of("theme.json not found")));

        if (!name.equals(json.path("name").asText())) {
            errors.add("name must be " + name);
        }
        String version = json.path("version").asText();
        if (!VERSION.matcher(version).matches()) {
            errors.add("version is missing or invalid");
        }
        Map<String, String> menuLocations = labels(json.path("menuLocations"), "menuLocations", errors);
        Map<String, String> regions = labels(json.path("regions"), "regions", errors);
        Map<String, Map<String, String>> layouts = new LinkedHashMap<>();
        json.path("layouts").fields().forEachRemaining(entry -> {
            if (!entry.getKey().equals("post") && !entry.getKey().equals("page")) {
                errors.add("layouts." + entry.getKey() + ": only post and page have layout variants");
            }
            Map<String, String> variants = labels(entry.getValue(), "layouts." + entry.getKey(), errors);
            String prefix = entry.getKey().equals("post") ? "single-layout-" : "page-layout-";
            variants.keySet().stream()
                    .filter(variant -> !files.exists("templates/" + prefix + variant + ".html"))
                    .forEach(variant -> errors.add("layouts." + entry.getKey() + "." + variant + ": template "
                            + prefix + variant + ".html is missing"));
            layouts.put(entry.getKey(), variants);
        });

        Map<String, Object> settings = Map.of();
        SettingsSchema schema = NO_SETTINGS;
        if (json.has("settings")) {
            try {
                schema = SettingsSchema.of(json.get("settings"));
                SettingsSchema.Result result = schema.validate(null);
                if (result.valid()) {
                    settings = result.values();
                } else {
                    errors.add("settings: " + result.errors());
                }
            } catch (IllegalArgumentException e) {
                errors.add("settings: " + e.getMessage());
            }
        }

        ThemeFacts facts = new ThemeFacts(menuLocations.keySet(),
                widgetStyles(json.path("widgetStyles"), widgetTypes, errors));
        JsonNode themeSettings = schema.json().path("properties");
        Map<String, List<WidgetInstance>> widgets = new LinkedHashMap<>();
        json.path("defaultWidgets").fields().forEachRemaining(entry -> {
            String region = entry.getKey();
            if (!regions.containsKey(region)) {
                errors.add("defaultWidgets." + region + ": region is not declared");
                return;
            }
            List<WidgetInstance> instances = new ArrayList<>();
            int index = 0;
            for (JsonNode widget : entry.getValue()) {
                String where = "defaultWidgets." + region + "[" + index + "]";
                widget(widget, region, index++, where, widgetTypes, facts, themeSettings, errors)
                        .ifPresent(instances::add);
            }
            widgets.put(region, List.copyOf(instances));
        });

        if (!files.exists("templates/index.html")) {
            errors.add("templates/index.html is missing");
        }
        String stylesheet = stylesheet(files, errors);
        if (!errors.isEmpty()) {
            throw new ThemeException(name, errors);
        }
        return new Theme(name, json.path("title").asText(name), version, menuLocations, regions, layouts,
                widgets, settings, schema, stylesheet, files);
    }

    private static Optional<WidgetInstance> widget(JsonNode widget, String region, int index, String where,
            WidgetTypes widgetTypes, ThemeFacts facts, JsonNode themeSettings, List<String> errors) {
        Optional<WidgetType> type = widgetTypes.find(widget.path("type").asText());
        if (type.isEmpty()) {
            errors.add(where + ": unknown widget type '" + widget.path("type").asText() + "'");
            return Optional.empty();
        }
        Optional<Display> display = widget.has("display")
                ? Display.parse(widget.path("display").asText()) : Optional.of(Display.ALL);
        if (display.isEmpty()) {
            errors.add(where + ".display: must be all, guests or members");
            return Optional.empty();
        }
        SettingsSchema.Result settings = type.get().settingsSchema().validate(widget.get("settings"));
        if (!settings.valid()) {
            settings.errors().forEach(error -> errors.add(where + ".settings." + error));
            return Optional.empty();
        }
        List<String> themeErrors = type.get().checkAgainstTheme(settings.values(), facts);
        themeErrors.forEach(error -> errors.add(where + ".settings." + error));
        if (!themeErrors.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new WidgetInstance(region + "-" + (index + 1), region, type.get(), settings.values(),
                settingsFrom(widget.path("settingsFrom"), where + ".settingsFrom", type.get(), themeSettings, errors),
                display.get()));
    }

    /**
     * {@code settingsFrom}: widget settings whose value comes from a theme setting. Saved theme
     * settings are validated only against the theme's schema, so that schema must not allow
     * anything the widget's would reject.
     */
    private static Map<String, String> settingsFrom(JsonNode node, String where, WidgetType type,
            JsonNode themeSettings, List<String> errors) {
        Map<String, String> sources = new LinkedHashMap<>();
        if (node.isMissingNode()) {
            return sources;
        }
        if (!node.isObject()) {
            errors.add(where + ": must be an object");
            return sources;
        }
        JsonNode widgetSettings = type.settingsSchema().json().path("properties");
        node.fields().forEachRemaining(entry -> {
            String name = entry.getKey();
            String source = entry.getValue().asText();
            JsonNode property = themeSettings.path(source);
            int limit = widgetSettings.path(name).path("maxLength").asInt(Integer.MAX_VALUE);
            if (!type.settingsFromTheme().contains(name)) {
                errors.add(where + "." + name + ": cannot come from a theme setting");
            } else if (!property.path("type").asText().equals("string")) {
                errors.add(where + "." + name + ": '" + source + "' is not a string setting of the theme");
            } else if (property.path("maxLength").asInt(Integer.MAX_VALUE) > limit) {
                errors.add(where + "." + name + ": '" + source + "' needs a maxLength of at most " + limit);
            } else {
                sources.put(name, source);
            }
        });
        return sources;
    }

    /** {@code widgetStyles}: extra display styles per widget type, implemented by the theme's partials. */
    private static Map<String, Set<String>> widgetStyles(JsonNode node, WidgetTypes widgetTypes, List<String> errors) {
        Map<String, Set<String>> styles = new LinkedHashMap<>();
        if (node.isMissingNode()) {
            return styles;
        }
        if (!node.isObject()) {
            errors.add("widgetStyles: must be an object");
            return styles;
        }
        node.fields().forEachRemaining(entry -> {
            String where = "widgetStyles." + entry.getKey();
            if (widgetTypes.find(entry.getKey()).isEmpty()) {
                errors.add(where + ": unknown widget type");
                return;
            }
            if (!entry.getValue().isArray()) {
                errors.add(where + ": must be an array of style names");
                return;
            }
            Set<String> names = new LinkedHashSet<>();
            for (JsonNode style : entry.getValue()) {
                if (style.isTextual() && STYLE.matcher(style.asText()).matches()) {
                    names.add(style.asText());
                } else {
                    errors.add(where + ": invalid style name " + style);
                }
            }
            styles.put(entry.getKey(), names);
        });
        return styles;
    }

    private static Map<String, String> labels(JsonNode node, String where, List<String> errors) {
        Map<String, String> labels = new LinkedHashMap<>();
        if (node.isMissingNode()) {
            return labels;
        }
        if (!node.isObject()) {
            errors.add(where + ": must be an object");
            return labels;
        }
        node.fields().forEachRemaining(entry -> {
            if (!NAME.matcher(entry.getKey()).matches()) {
                errors.add(where + "." + entry.getKey() + ": invalid name");
            } else {
                labels.put(entry.getKey(), entry.getValue().asText());
            }
        });
        return labels;
    }

    /** The hashed stylesheet named in {@code assets/manifest.json} (written by the theme build). */
    private static String stylesheet(ThemeFiles files, List<String> errors) {
        Optional<String> manifest = files.read("assets/manifest.json");
        if (manifest.isEmpty()) {
            return null;
        }
        String stylesheet = parse(manifest.get()).path("stylesheet").asText();
        if (!ThemeFiles.isSafe(stylesheet) || !files.exists("assets/" + stylesheet)) {
            errors.add("assets/manifest.json: stylesheet " + stylesheet + " not found");
        }
        return stylesheet;
    }

    private static JsonNode parse(String json) {
        try {
            return JSON.readTree(json);
        } catch (IOException e) {
            throw new IllegalArgumentException("invalid JSON: " + e.getMessage(), e);
        }
    }
}

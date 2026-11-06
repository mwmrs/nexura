package de.mwmrs.nexura.core.plugin;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.schema.SettingsSchema;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * A plugin's descriptor {@code META-INF/nexura-plugin.json} (SPEC §12). The package of its
 * classes, its table prefix and its resource folders follow from the ID.
 *
 * @param settingsSchema the schema as written, for the admin form
 * @param migrations     SQL files in {@code db/plugins/<id>/}, listed because Quarkus fixes the
 *                       Flyway file list at build time
 * @param contentKeys    keys a {@code ContentDataContributor} adds to {@code content}
 * @param templateKeys   top-level keys a {@code TemplateDataContributor} adds to templates
 * @param adminPages     pages the plugin adds to the admin, in menu order
 */
public record PluginDescriptor(
        String id,
        String name,
        String version,
        String description,
        boolean enabledByDefault,
        JsonNode settingsSchema,
        SettingsSchema settings,
        List<String> migrations,
        Set<String> contentKeys,
        Set<String> templateKeys,
        List<AdminPage> adminPages) {

    public static final String RESOURCE = "META-INF/nexura-plugin.json";
    public static final String PACKAGE_ROOT = "de.mwmrs.nexura.plugins.";

    static final Pattern ID = Pattern.compile("^[a-z][a-z0-9]*(-[a-z0-9]+)*$");
    static final int MAX_ID = 32;
    private static final Pattern MIGRATION = Pattern.compile("^V[0-9]+(_[0-9]+)*__[a-z0-9_]+\\.sql$");
    private static final Pattern KEY = Pattern.compile("^[a-z][a-zA-Z0-9]{0,39}$");
    private static final Pattern PAGE_PATH = Pattern.compile("^[a-z][a-z0-9]*(-[a-z0-9]+)*$");
    private static final Pattern COMPONENT = Pattern.compile("^[A-Z][A-Za-z0-9]{0,59}$");
    private static final Set<String> FIELDS = Set.of("id", "name", "version", "description", "enabledByDefault",
            "settings", "migrations", "contentKeys", "templateKeys", "adminPages");
    private static final Set<String> PAGE_FIELDS = Set.of("path", "title", "component", "roles", "tile");
    private static final ObjectMapper JSON = new ObjectMapper();
    /**
     * First segments of built-in partial and widget names ({@code partials/entry-header},
     * {@code widgets/site-branding} …): partials named after a plugin belong to it, so a plugin
     * must not be called like them.
     */
    static final Set<String> RESERVED = Set.of("auth", "categories", "entry", "featured", "front", "layout", "menu",
            "meta", "post", "recent", "search", "site", "tags", "header", "footer", "sidebar", "pagination", "nexura",
            "plugin", "plugins", "core", "theme");

    public PluginDescriptor {
        migrations = List.copyOf(migrations);
        contentKeys = Set.copyOf(contentKeys);
        templateKeys = Set.copyOf(templateKeys);
        adminPages = List.copyOf(adminPages);
    }

    /** {@code de.mwmrs.nexura.plugins.<id without hyphens>}. */
    public String packageName() {
        return PACKAGE_ROOT + id.replace("-", "");
    }

    /** Every table, index and sequence of the plugin starts with this, e.g. {@code plg_reading_time_}. */
    public String tablePrefix() {
        return "plg_" + id.replace('-', '_') + "_";
    }

    /** Flyway history of the plugin's migrations, separate from the core history. */
    public String historyTable() {
        return tablePrefix() + "schema_history";
    }

    /** Classpath folder of the plugin's partials ({@code widgets/}, {@code partials/}, {@code blocks/}). */
    public String templateRoot() {
        return "nexura/plugins/" + id + "/";
    }

    /** Classpath folder of the plugin's migrations. */
    public String migrationRoot() {
        return "db/plugins/" + id + "/";
    }

    /** Whether the class belongs to this plugin, by its package. */
    public boolean owns(Class<?> type) {
        String name = type.getPackageName();
        return name.equals(packageName()) || name.startsWith(packageName() + ".");
    }

    /**
     * Reads and checks a descriptor.
     *
     * @param source where it comes from, for error messages
     * @throws PluginException if it is invalid
     */
    public static PluginDescriptor read(InputStream in, String source) {
        JsonNode json;
        try {
            json = JSON.readTree(in);
        } catch (IOException e) {
            throw new PluginException("Unreadable plugin descriptor " + source, e);
        }
        return parse(json, source);
    }

    static PluginDescriptor parse(JsonNode json, String source) {
        List<String> errors = new ArrayList<>();
        if (json == null || !json.isObject()) {
            throw new PluginException("Plugin descriptor " + source + " must be a JSON object");
        }
        json.fieldNames().forEachRemaining(name -> {
            if (!FIELDS.contains(name)) {
                errors.add("unknown field " + name);
            }
        });
        String id = json.path("id").asText("");
        if (id.length() > MAX_ID || !ID.matcher(id).matches()) {
            errors.add("id must match " + ID.pattern() + " and have at most " + MAX_ID + " characters");
        } else if (RESERVED.contains(id.split("-")[0])) {
            errors.add("id must not start with " + id.split("-")[0] + ", which names built-in partials");
        }
        String name = text(json, "name", 100, true, errors);
        String version = text(json, "version", 40, true, errors);
        String description = text(json, "description", 500, false, errors);
        JsonNode enabled = json.get("enabledByDefault");
        if (enabled != null && !enabled.isBoolean()) {
            errors.add("enabledByDefault must be true or false");
        }
        JsonNode schemaJson = json.has("settings") ? json.get("settings") : emptySchema();
        SettingsSchema schema = null;
        try {
            schema = SettingsSchema.of(schemaJson);
        } catch (IllegalArgumentException e) {
            errors.add("settings: " + e.getMessage());
        }
        List<String> migrations = new ArrayList<>();
        for (String file : strings(json, "migrations", errors)) {
            if (!MIGRATION.matcher(file).matches()) {
                errors.add("migration " + file + " must match " + MIGRATION.pattern());
            } else if (migrations.contains(file)) {
                errors.add("migration " + file + " is listed twice");
            } else {
                migrations.add(file);
            }
        }
        Set<String> contentKeys = keys(json, "contentKeys", errors);
        Set<String> templateKeys = keys(json, "templateKeys", errors);
        List<AdminPage> adminPages = adminPages(json, errors);
        if (!errors.isEmpty()) {
            throw new PluginException("Invalid plugin descriptor " + source + ": " + String.join("; ", errors));
        }
        return new PluginDescriptor(id, name, version, description, enabled != null && enabled.asBoolean(),
                schemaJson, schema, migrations, contentKeys, templateKeys, adminPages);
    }

    private static List<AdminPage> adminPages(JsonNode json, List<String> errors) {
        JsonNode value = json.get("adminPages");
        List<AdminPage> pages = new ArrayList<>();
        if (value == null || value.isNull()) {
            return pages;
        }
        if (!value.isArray()) {
            errors.add("adminPages must be an array of objects");
            return pages;
        }
        Set<String> paths = new LinkedHashSet<>();
        Set<String> components = new LinkedHashSet<>();
        for (JsonNode page : value) {
            if (!page.isObject()) {
                errors.add("adminPages must be an array of objects");
                return List.of();
            }
            int before = errors.size();
            page.fieldNames().forEachRemaining(name -> {
                if (!PAGE_FIELDS.contains(name)) {
                    errors.add("adminPages: unknown field " + name);
                }
            });
            String path = page.path("path").asText("");
            if (path.length() > MAX_ID || !PAGE_PATH.matcher(path).matches()) {
                errors.add("adminPages: path must match " + PAGE_PATH.pattern());
            } else if (!paths.add(path)) {
                errors.add("adminPages: path " + path + " is listed twice");
            }
            String title = text(page, "title", 60, true, errors);
            String component = component(page, "component", true, components, errors);
            String tile = component(page, "tile", false, components, errors);
            Set<Role> roles = new LinkedHashSet<>();
            for (String code : strings(page, "roles", errors)) {
                Role role = staffRole(code);
                if (role == null) {
                    errors.add("adminPages: role " + code + " must be admin, editor, author or contributor");
                } else {
                    roles.add(role);
                }
            }
            if (roles.isEmpty()) {
                errors.add("adminPages: roles must name at least one staff role");
            }
            if (errors.size() == before) {
                pages.add(new AdminPage(path, title, component, roles, tile));
            }
        }
        return pages;
    }

    private static String component(JsonNode page, String field, boolean required, Set<String> seen,
            List<String> errors) {
        JsonNode value = page.get(field);
        if (value == null || value.isNull()) {
            if (required) {
                errors.add("adminPages: " + field + " is required");
            }
            return null;
        }
        String name = value.asText("");
        if (!value.isTextual() || !COMPONENT.matcher(name).matches()) {
            errors.add("adminPages: " + field + " must match " + COMPONENT.pattern());
            return null;
        }
        if (!seen.add(name)) {
            errors.add("adminPages: component " + name + " is used twice");
        }
        return name;
    }

    private static Role staffRole(String code) {
        for (Role role : Role.values()) {
            if (role.isStaff() && role.code().equals(code)) {
                return role;
            }
        }
        return null;
    }

    private static ObjectNode emptySchema() {
        ObjectNode schema = JsonNodeFactory.instance.objectNode();
        schema.put("type", "object");
        schema.putObject("properties");
        schema.put("additionalProperties", false);
        return schema;
    }

    private static String text(JsonNode json, String field, int max, boolean required, List<String> errors) {
        JsonNode value = json.get(field);
        if (value == null || value.isNull()) {
            if (required) {
                errors.add(field + " is required");
            }
            return null;
        }
        if (!value.isTextual() || value.asText().isBlank() || value.asText().length() > max) {
            errors.add(field + " must be a non-empty string of at most " + max + " characters");
            return null;
        }
        return value.asText().strip();
    }

    private static List<String> strings(JsonNode json, String field, List<String> errors) {
        JsonNode value = json.get(field);
        List<String> result = new ArrayList<>();
        if (value == null || value.isNull()) {
            return result;
        }
        if (!value.isArray()) {
            errors.add(field + " must be an array of strings");
            return result;
        }
        for (JsonNode item : value) {
            if (!item.isTextual()) {
                errors.add(field + " must be an array of strings");
                return List.of();
            }
            result.add(item.asText());
        }
        return result;
    }

    private static Set<String> keys(JsonNode json, String field, List<String> errors) {
        Set<String> keys = new LinkedHashSet<>();
        for (String key : strings(json, field, errors)) {
            if (!KEY.matcher(key).matches()) {
                errors.add(field + ": " + key + " must match " + KEY.pattern());
            } else if (!keys.add(key)) {
                errors.add(field + ": " + key + " is listed twice");
            }
        }
        return keys;
    }
}

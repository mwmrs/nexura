package de.mwmrs.nexura.core.plugin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.mwmrs.nexura.core.access.Role;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PluginDescriptorTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void readsACompleteDescriptor() {
        PluginDescriptor plugin = parse("""
                {"id": "reading-time", "name": "Lesezeit", "version": "1.0.0", "description": "x",
                 "enabledByDefault": true,
                 "settings": {"type": "object", "properties": {"n": {"type": "integer", "default": 2}},
                              "additionalProperties": false},
                 "migrations": ["V1__init.sql", "V2_1__more.sql"],
                 "contentKeys": ["readingTime"], "templateKeys": ["readingBanner"]}
                """);
        assertEquals("de.mwmrs.nexura.plugins.readingtime", plugin.packageName());
        assertEquals("plg_reading_time_", plugin.tablePrefix());
        assertEquals("plg_reading_time_schema_history", plugin.historyTable());
        assertEquals("nexura/plugins/reading-time/", plugin.templateRoot());
        assertEquals("db/plugins/reading-time/", plugin.migrationRoot());
        assertEquals(List.of("V1__init.sql", "V2_1__more.sql"), plugin.migrations());
        assertEquals(Set.of("readingTime"), plugin.contentKeys());
        assertTrue(plugin.enabledByDefault());
        assertEquals(2, plugin.settings().validate(null).values().get("n"));
    }

    @Test
    void defaultsAreDisabledAndWithoutSettings() {
        PluginDescriptor plugin = parse("{\"id\": \"minimal\", \"name\": \"M\", \"version\": \"1\"}");
        assertFalse(plugin.enabledByDefault());
        assertTrue(plugin.settings().validate(null).values().isEmpty());
        assertTrue(plugin.migrations().isEmpty());
    }

    @Test
    void readsAdminPages() {
        PluginDescriptor plugin = parse("""
                {"id": "pages", "name": "P", "version": "1",
                 "adminPages": [{"path": "moderation", "title": "Kommentare", "component": "Moderation",
                                 "roles": ["admin", "author"], "tile": "ModerationTile"},
                                {"path": "stats", "title": "Statistik", "component": "Stats", "roles": ["admin"]}]}
                """);
        assertEquals(List.of(
                new AdminPage("moderation", "Kommentare", "Moderation", Set.of(Role.ADMIN, Role.AUTHOR), "ModerationTile"),
                new AdminPage("stats", "Statistik", "Stats", Set.of(Role.ADMIN), null)), plugin.adminPages());
        assertTrue(parse("{\"id\": \"none\", \"name\": \"M\", \"version\": \"1\"}").adminPages().isEmpty());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{}                                                                        | adminPages must be an array",
            "[{\"path\": \"Bad\", \"title\": \"t\", \"component\": \"C\", \"roles\": [\"admin\"]}] | path must match",
            "[{\"path\": \"a\", \"component\": \"C\", \"roles\": [\"admin\"]}]               | title is required",
            "[{\"path\": \"a\", \"title\": \"t\", \"component\": \"../x\", \"roles\": [\"admin\"]}] | component must match",
            "[{\"path\": \"a\", \"title\": \"t\", \"component\": \"C\", \"roles\": [\"member\"]}] | role member",
            "[{\"path\": \"a\", \"title\": \"t\", \"component\": \"C\", \"roles\": []}]       | at least one staff role",
            "[{\"path\": \"a\", \"title\": \"t\", \"component\": \"C\", \"roles\": [\"admin\"], \"x\": 1}] | unknown field x",
            "[{\"path\": \"a\", \"title\": \"t\", \"component\": \"C\", \"roles\": [\"admin\"]}, {\"path\": \"a\", \"title\": \"t\", \"component\": \"D\", \"roles\": [\"admin\"]}] | path a is listed twice",
            "[{\"path\": \"a\", \"title\": \"t\", \"component\": \"C\", \"roles\": [\"admin\"], \"tile\": \"C\"}] | component C is used twice"})
    void rejectsInvalidAdminPages(String pages, String error) {
        String json = "{\"id\": \"ok\", \"name\": \"n\", \"version\": \"1\", \"adminPages\": " + pages + "}";
        PluginException e = assertThrows(PluginException.class, () -> parse(json));
        assertTrue(e.getMessage().contains(error), e.getMessage());
    }

    @Test
    void ownsClassesOfItsPackageOnly() {
        PluginDescriptor plugin = parse("{\"id\": \"owner\", \"name\": \"M\", \"version\": \"1\"}");
        assertFalse(plugin.owns(String.class));
        assertFalse(plugin.owns(PluginDescriptor.class));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{\"id\": \"Bad\", \"name\": \"n\", \"version\": \"1\"}                       | id must match",
            "{\"id\": \"a--b\", \"name\": \"n\", \"version\": \"1\"}                      | id must match",
            "{\"id\": \"search-plus\", \"name\": \"n\", \"version\": \"1\"}               | must not start with search",
            "{\"id\": \"ok\", \"version\": \"1\"}                                         | name is required",
            "{\"id\": \"ok\", \"name\": \"n\", \"version\": \"1\", \"evil\": 1}           | unknown field evil",
            "{\"id\": \"ok\", \"name\": \"n\", \"version\": \"1\", \"migrations\": [\"x.sql\"]}  | migration x.sql",
            "{\"id\": \"ok\", \"name\": \"n\", \"version\": \"1\", \"contentKeys\": [\"a-b\"]}   | contentKeys: a-b",
            "{\"id\": \"ok\", \"name\": \"n\", \"version\": \"1\", \"settings\": {\"type\": \"array\"}} | settings:",
            "{\"id\": \"ok\", \"name\": \"n\", \"version\": \"1\", \"enabledByDefault\": \"yes\"} | enabledByDefault"})
    void rejectsInvalidDescriptors(String json, String error) {
        PluginException e = assertThrows(PluginException.class, () -> parse(json));
        assertTrue(e.getMessage().contains(error), e.getMessage());
    }

    @Test
    void registryRejectsDuplicatesAndPackageCollisions() {
        PluginDescriptor a = parse("{\"id\": \"ab\", \"name\": \"n\", \"version\": \"1\"}");
        PluginDescriptor b = parse("{\"id\": \"a-b\", \"name\": \"n\", \"version\": \"1\"}");
        assertTrue(assertThrows(PluginException.class, () -> new PluginRegistry(List.of(a, a))).getMessage()
                .contains("installed twice"));
        assertTrue(assertThrows(PluginException.class, () -> new PluginRegistry(List.of(a, b))).getMessage()
                .contains("same package"));
        assertEquals(List.of("ab"), new PluginRegistry(List.of(a)).all().stream().map(PluginDescriptor::id).toList());
    }

    private static PluginDescriptor parse(String json) {
        try {
            JsonNode node = JSON.readTree(json);
            return PluginDescriptor.parse(node, "test");
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }
}

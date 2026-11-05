package de.mwmrs.nexura.core.plugin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.BufferedReader;
import java.io.IOException;
import java.util.List;
import org.flywaydb.core.api.resource.LoadableResource;
import org.junit.jupiter.api.Test;

class PluginResourceProviderTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void servesExactlyTheListedMigrations() throws IOException {
        PluginResourceProvider provider = new PluginResourceProvider(plugin("[\"V1__first.sql\"]"),
                getClass().getClassLoader());
        List<LoadableResource> found = List.copyOf(provider.getResources("V", new String[] {".sql"}));
        assertEquals(1, found.size());
        assertEquals("V1__first.sql", found.getFirst().getFilename());
        try (BufferedReader reader = new BufferedReader(found.getFirst().read())) {
            assertTrue(reader.readLine().startsWith("CREATE TABLE plg_sample_"));
        }
        assertTrue(provider.getResources("R", new String[] {".sql"}).isEmpty());
        assertNull(provider.getResource("V9__other.sql"));
    }

    @Test
    void refusesListedButMissingMigrations() {
        assertThrows(PluginException.class, () -> new PluginResourceProvider(plugin("[\"V2__missing.sql\"]"),
                getClass().getClassLoader()));
    }

    private static PluginDescriptor plugin(String migrations) throws IOException {
        return PluginDescriptor.parse(JSON.readTree("{\"id\": \"sample\", \"name\": \"n\", \"version\": \"1\","
                + " \"migrations\": " + migrations + "}"), "test");
    }
}

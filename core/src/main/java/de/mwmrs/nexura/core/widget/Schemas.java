package de.mwmrs.nexura.core.widget;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.mwmrs.nexura.core.schema.SettingsSchema;
import java.io.UncheckedIOException;

final class Schemas {

    private static final ObjectMapper JSON = new ObjectMapper();

    private Schemas() {
    }

    /** Parses a schema written with single quotes for readability. */
    static SettingsSchema parse(String json) {
        try {
            return SettingsSchema.of(JSON.readTree(json.replace('\'', '"')));
        } catch (JsonProcessingException e) {
            throw new UncheckedIOException(e);
        }
    }
}

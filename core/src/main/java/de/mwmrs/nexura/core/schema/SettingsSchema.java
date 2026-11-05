package de.mwmrs.nexura.core.schema;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A small subset of JSON Schema for settings of widgets and themes (SPEC §10.3, §10.6):
 * an object of flat properties of type {@code boolean}, {@code integer} or {@code string} with
 * {@code default}, {@code minimum}/{@code maximum}, {@code enum}, {@code maxLength} and
 * {@code required}. Unknown properties are rejected. Keywords outside this subset make the
 * schema itself invalid, so a theme cannot rely on validation that does not happen.
 */
public final class SettingsSchema {

    private static final Set<String> SCHEMA_KEYWORDS = Set.of("type", "properties", "required",
            "additionalProperties", "title", "description");
    private static final Set<String> PROPERTY_KEYWORDS = Set.of("type", "default", "minimum", "maximum", "enum",
            "maxLength", "title", "description");
    private static final Set<String> TYPES = Set.of("boolean", "integer", "string");

    private final JsonNode schema;

    private SettingsSchema(JsonNode schema) {
        this.schema = schema;
    }

    /**
     * Parses and checks a schema.
     *
     * @throws IllegalArgumentException if the schema uses anything outside the supported subset
     */
    public static SettingsSchema of(JsonNode schema) {
        List<String> errors = new ArrayList<>();
        if (schema == null || !schema.isObject() || !"object".equals(schema.path("type").asText())) {
            throw new IllegalArgumentException("settings schema must be of type object");
        }
        schema.fieldNames().forEachRemaining(name -> {
            if (!SCHEMA_KEYWORDS.contains(name)) {
                errors.add("unsupported keyword " + name);
            }
        });
        if (schema.has("additionalProperties") && schema.get("additionalProperties").asBoolean(true)) {
            errors.add("additionalProperties must be false");
        }
        schema.path("properties").fields().forEachRemaining(entry -> {
            JsonNode property = entry.getValue();
            String type = property.path("type").asText();
            if (!TYPES.contains(type)) {
                errors.add(entry.getKey() + ": unsupported type " + type);
            }
            property.fieldNames().forEachRemaining(name -> {
                if (!PROPERTY_KEYWORDS.contains(name)) {
                    errors.add(entry.getKey() + ": unsupported keyword " + name);
                }
            });
            if (property.has("default") && !checkValue(property, property.get("default")).isEmpty()) {
                errors.add(entry.getKey() + ": default does not match the schema");
            }
        });
        schema.path("required").forEach(name -> {
            if (!schema.path("properties").has(name.asText())) {
                errors.add("required property " + name.asText() + " is not declared");
            }
        });
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException("Invalid settings schema: " + String.join("; ", errors));
        }
        return new SettingsSchema(schema);
    }

    /** The schema as written, e.g. for a settings form in the admin. */
    public JsonNode json() {
        return schema.deepCopy();
    }

    /** A problem with one setting; {@code name} is null when the settings as a whole are wrong. */
    public record Problem(String name, String message) {

        @Override
        public String toString() {
            return name == null ? message : name + ": " + message;
        }
    }

    /** Result of validating settings: the values with defaults applied, or the problems. */
    public record Result(Map<String, Object> values, List<Problem> problems) {

        public boolean valid() {
            return problems.isEmpty();
        }

        /** The problems as text, e.g. {@code count: must be at least 1}. */
        public List<String> errors() {
            return problems.stream().map(Problem::toString).toList();
        }
    }

    public Result validate(JsonNode settings) {
        List<Problem> errors = new ArrayList<>();
        Map<String, Object> values = new LinkedHashMap<>();
        if (settings != null && !settings.isNull() && !settings.isObject()) {
            return new Result(Map.of(), List.of(new Problem(null, "settings must be an object")));
        }
        JsonNode properties = schema.path("properties");
        if (settings != null && settings.isObject()) {
            Iterator<String> names = settings.fieldNames();
            while (names.hasNext()) {
                String name = names.next();
                if (!properties.has(name)) {
                    errors.add(new Problem(name, "unknown setting"));
                }
            }
        }
        Set<String> required = new HashSet<>();
        schema.path("required").forEach(name -> required.add(name.asText()));
        properties.fields().forEachRemaining(entry -> {
            String name = entry.getKey();
            JsonNode property = entry.getValue();
            JsonNode value = settings == null ? null : settings.get(name);
            if (value == null || value.isNull()) {
                if (property.has("default")) {
                    values.put(name, toJava(property.get("default")));
                } else if (required.contains(name)) {
                    errors.add(new Problem(name, "required"));
                }
                return;
            }
            List<String> problems = checkValue(property, value);
            if (problems.isEmpty()) {
                values.put(name, toJava(value));
            } else {
                problems.forEach(problem -> errors.add(new Problem(name, problem)));
            }
        });
        return new Result(errors.isEmpty() ? Map.copyOf(values) : Map.of(), List.copyOf(errors));
    }

    private static List<String> checkValue(JsonNode property, JsonNode value) {
        List<String> problems = new ArrayList<>();
        switch (property.path("type").asText()) {
            case "boolean" -> {
                if (!value.isBoolean()) {
                    problems.add("must be true or false");
                }
            }
            case "integer" -> {
                if (!value.isIntegralNumber() || !value.canConvertToInt()) {
                    problems.add("must be an integer");
                } else {
                    if (property.has("minimum") && value.asInt() < property.get("minimum").asInt()) {
                        problems.add("must be at least " + property.get("minimum").asInt());
                    }
                    if (property.has("maximum") && value.asInt() > property.get("maximum").asInt()) {
                        problems.add("must be at most " + property.get("maximum").asInt());
                    }
                }
            }
            case "string" -> {
                if (!value.isTextual()) {
                    problems.add("must be a string");
                } else if (property.has("maxLength") && value.asText().length() > property.get("maxLength").asInt()) {
                    problems.add("must be at most " + property.get("maxLength").asInt() + " characters");
                }
            }
            default -> problems.add("has an unsupported type");
        }
        if (problems.isEmpty() && property.has("enum")) {
            boolean listed = false;
            for (JsonNode option : property.get("enum")) {
                listed |= option.equals(value);
            }
            if (!listed) {
                problems.add("must be one of " + property.get("enum"));
            }
        }
        return problems;
    }

    private static Object toJava(JsonNode value) {
        if (value.isBoolean()) {
            return value.asBoolean();
        }
        if (value.isIntegralNumber()) {
            return value.asInt();
        }
        return value.asText();
    }
}

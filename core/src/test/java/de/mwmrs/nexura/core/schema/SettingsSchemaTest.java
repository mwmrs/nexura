package de.mwmrs.nexura.core.schema;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SettingsSchemaTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static JsonNode json(String text) throws IOException {
        return JSON.readTree(text.replace('\'', '"'));
    }

    private static SettingsSchema schema() throws IOException {
        return SettingsSchema.of(json("""
                {'type':'object','additionalProperties':false,'required':['location'],'properties':{
                  'location':{'type':'string','maxLength':10},
                  'count':{'type':'integer','minimum':1,'maximum':24,'default':5},
                  'style':{'type':'string','enum':['list','cards'],'default':'list'},
                  'show':{'type':'boolean','default':true}}}"""));
    }

    @Test
    void appliesDefaults() throws IOException {
        SettingsSchema.Result result = schema().validate(json("{'location':'primary'}"));
        assertEquals(List.of(), result.errors());
        assertEquals(Map.of("location", "primary", "count", 5, "style", "list", "show", true), result.values());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "{}                                          | location: required",
            "{'location':'p','count':0}                  | count: must be at least 1",
            "{'location':'p','count':25}                 | count: must be at most 24",
            "{'location':'p','count':'5'}                | count: must be an integer",
            "{'location':'p','count':1.5}                | count: must be an integer",
            "{'location':'p','style':'hero'}             | style: must be one of",
            "{'location':'p','show':'yes'}               | show: must be true or false",
            "{'location':'01234567890'}                  | location: must be at most 10 characters",
            "{'location':'p','css':'color:red'}          | css: unknown setting"})
    void rejectsInvalidSettings(String settings, String error) throws IOException {
        List<String> errors = schema().validate(json(settings)).errors();
        assertTrue(errors.stream().anyMatch(e -> e.startsWith(error)), errors::toString);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "{'type':'array'}",
            "{'type':'object','properties':{'a':{'type':'object'}}}",
            "{'type':'object','properties':{'a':{'type':'string','pattern':'.*'}}}",
            "{'type':'object','additionalProperties':true,'properties':{}}",
            "{'type':'object','properties':{'a':{'type':'integer','maximum':3,'default':4}}}",
            "{'type':'object','required':['x'],'properties':{}}",
            "{'type':'object','$ref':'#/x'}"})
    void rejectsSchemasOutsideTheSubset(String schema) {
        assertThrows(IllegalArgumentException.class, () -> SettingsSchema.of(json(schema)));
    }

    @Test
    void problemsNameTheSetting() throws IOException {
        SettingsSchema.Result result = schema().validate(json("{'count': 0, 'extra': 1}"));
        assertEquals(List.of(new SettingsSchema.Problem("extra", "unknown setting"),
                new SettingsSchema.Problem("location", "required"),
                new SettingsSchema.Problem("count", "must be at least 1")), result.problems());
        assertEquals(List.of(new SettingsSchema.Problem(null, "settings must be an object")),
                schema().validate(json("[1]")).problems());
    }
}

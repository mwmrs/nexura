package de.mwmrs.nexura.core.content;

import com.fasterxml.jackson.annotation.JsonValue;
import jakarta.persistence.AttributeConverter;
import java.util.Arrays;

/**
 * Journalistic format of a post (SPEC §5.2), shown as a label in lists and on the post itself.
 * Posts without a format are ordinary news items and carry no label. Pages have no format.
 */
public enum ContentFormat {
    BREAKING("breaking", "Eilmeldung"),
    LIVEBLOG("liveblog", "Liveblog"),
    VIDEO("video", "Video"),
    COMMENTARY("commentary", "Kommentar"),
    ANALYSIS("analysis", "Analyse"),
    OPINION("opinion", "Meinung"),
    FAQ("faq", "FAQ"),
    BACKGROUND("background", "Hintergrund"),
    INTERVIEW("interview", "Interview"),
    FEATURE("feature", "Reportage"),
    FACT_CHECK("fact-check", "Faktencheck");

    private final String code;
    private final String label;

    ContentFormat(String code, String label) {
        this.code = code;
        this.label = label;
    }

    /** As stored in the database, used in the API and as a CSS class suffix in themes. */
    @JsonValue
    public String code() {
        return code;
    }

    /** German display name. */
    public String label() {
        return label;
    }

    public static ContentFormat fromCode(String code) {
        return Arrays.stream(values())
                .filter(f -> f.code.equals(code))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("unknown content format: " + code));
    }

    public static class Converter implements AttributeConverter<ContentFormat, String> {
        @Override
        public String convertToDatabaseColumn(ContentFormat value) {
            return value == null ? null : value.code;
        }

        @Override
        public ContentFormat convertToEntityAttribute(String value) {
            return value == null ? null : fromCode(value);
        }
    }
}

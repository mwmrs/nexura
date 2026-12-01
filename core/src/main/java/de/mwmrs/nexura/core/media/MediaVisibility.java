package de.mwmrs.nexura.core.media;

import com.fasterxml.jackson.annotation.JsonValue;
import de.mwmrs.nexura.core.config.NexuraConfig;
import de.mwmrs.nexura.core.persistence.LowercaseEnumConverter;
import java.util.Locale;

/**
 * Who may fetch a medium (SPEC §11): everyone, or only viewers who may read a content item that
 * refers to it, and admins and editors.
 */
public enum MediaVisibility {
    PUBLIC,
    PROTECTED;

    /** Lower-case name, as stored in the database and used in the API. */
    @JsonValue
    public String code() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Visibility of uploads if nothing else is given: follows the one of new content. */
    public static MediaVisibility byDefault(NexuraConfig config) {
        return switch (config.content().defaultVisibility()) {
            case MEMBERS -> PROTECTED;
            case PUBLIC -> PUBLIC;
        };
    }

    public static class Converter extends LowercaseEnumConverter<MediaVisibility> {
        public Converter() {
            super(MediaVisibility.class);
        }
    }
}

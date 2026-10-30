package de.mwmrs.nexura.core.content;

import com.fasterxml.jackson.annotation.JsonValue;
import de.mwmrs.nexura.core.persistence.LowercaseEnumConverter;
import java.util.Locale;

/** Content type (SPEC §5.2). */
public enum ContentType {
    POST,
    PAGE;

    /** Lower-case name, as stored in the database and used in the API. */
    @JsonValue
    public String code() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static class Converter extends LowercaseEnumConverter<ContentType> {
        public Converter() {
            super(ContentType.class);
        }
    }
}

package de.mwmrs.nexura.core.term;

import com.fasterxml.jackson.annotation.JsonValue;
import de.mwmrs.nexura.core.persistence.LowercaseEnumConverter;
import java.util.Locale;

public enum Taxonomy {
    CATEGORY,
    TAG;

    /** Lower-case name, as stored in the database and used in the API. */
    @JsonValue
    public String code() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static class Converter extends LowercaseEnumConverter<Taxonomy> {
        public Converter() {
            super(Taxonomy.class);
        }
    }
}

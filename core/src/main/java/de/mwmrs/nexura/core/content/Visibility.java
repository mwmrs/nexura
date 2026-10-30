package de.mwmrs.nexura.core.content;

import com.fasterxml.jackson.annotation.JsonValue;
import de.mwmrs.nexura.core.persistence.LowercaseEnumConverter;
import java.util.Locale;

/** Who may read content without an ACL entry (SPEC §6.2). */
public enum Visibility {
    PUBLIC,
    MEMBERS,
    RESTRICTED;

    /** Lower-case name, as stored in the database and used in the API. */
    @JsonValue
    public String code() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static class Converter extends LowercaseEnumConverter<Visibility> {
        public Converter() {
            super(Visibility.class);
        }
    }
}

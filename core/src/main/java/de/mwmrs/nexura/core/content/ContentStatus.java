package de.mwmrs.nexura.core.content;

import com.fasterxml.jackson.annotation.JsonValue;
import de.mwmrs.nexura.core.persistence.LowercaseEnumConverter;
import java.util.Locale;

/** Workflow status (SPEC §5.2). New content is a draft. */
public enum ContentStatus {
    DRAFT,
    PENDING,
    SCHEDULED,
    PUBLISHED,
    TRASH;

    /** Lower-case name, as stored in the database and used in the API. */
    @JsonValue
    public String code() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static class Converter extends LowercaseEnumConverter<ContentStatus> {
        public Converter() {
            super(ContentStatus.class);
        }
    }
}

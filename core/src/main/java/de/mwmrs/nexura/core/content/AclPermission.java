package de.mwmrs.nexura.core.content;

import com.fasterxml.jackson.annotation.JsonValue;
import de.mwmrs.nexura.core.persistence.LowercaseEnumConverter;
import java.util.Locale;

/** Level of an ACL entry (SPEC §6.2). Each level includes the lower ones. */
public enum AclPermission {
    READ,
    WRITE,
    DELETE;

    public boolean includes(AclPermission other) {
        return compareTo(other) >= 0;
    }

    /** Lower-case name, as stored in the database and used in the API. */
    @JsonValue
    public String code() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static class Converter extends LowercaseEnumConverter<AclPermission> {
        public Converter() {
            super(AclPermission.class);
        }
    }
}

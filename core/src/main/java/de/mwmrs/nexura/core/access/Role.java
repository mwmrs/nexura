package de.mwmrs.nexura.core.access;

import com.fasterxml.jackson.annotation.JsonValue;
import de.mwmrs.nexura.core.persistence.LowercaseEnumConverter;
import java.util.Locale;

/** Global roles (SPEC §6.1), from most to least privileged. */
public enum Role {
    ADMIN,
    EDITOR,
    AUTHOR,
    CONTRIBUTOR,
    MEMBER;

    /** Roles that work in the admin. ACL levels above read only take effect for these (SPEC §6.2). */
    public boolean isStaff() {
        return this != MEMBER;
    }

    /** Lower-case name, as stored in the database and used in the API. */
    @JsonValue
    public String code() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static class Converter extends LowercaseEnumConverter<Role> {
        public Converter() {
            super(Role.class);
        }
    }
}

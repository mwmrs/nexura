package de.mwmrs.nexura.core.access;

import de.mwmrs.nexura.core.persistence.LowercaseEnumConverter;

/** Global roles (SPEC §6.1), from most to least privileged. */
public enum Role {
    ADMIN,
    EDITOR,
    AUTHOR,
    CONTRIBUTOR,
    MEMBER;

    /** Roles that work in the admin. ACL write and delete rights only apply to these (SPEC §6.2). */
    public boolean isStaff() {
        return this != MEMBER;
    }

    public static class Converter extends LowercaseEnumConverter<Role> {
        public Converter() {
            super(Role.class);
        }
    }
}

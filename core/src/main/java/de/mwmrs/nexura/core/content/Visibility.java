package de.mwmrs.nexura.core.content;

import de.mwmrs.nexura.core.persistence.LowercaseEnumConverter;

/** Who may read content without an ACL entry (SPEC §6.2). */
public enum Visibility {
    PUBLIC,
    MEMBERS,
    RESTRICTED;

    public static class Converter extends LowercaseEnumConverter<Visibility> {
        public Converter() {
            super(Visibility.class);
        }
    }
}

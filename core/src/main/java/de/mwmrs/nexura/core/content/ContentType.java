package de.mwmrs.nexura.core.content;

import de.mwmrs.nexura.core.persistence.LowercaseEnumConverter;

/** Content type (SPEC §5.2). */
public enum ContentType {
    POST,
    PAGE;

    public static class Converter extends LowercaseEnumConverter<ContentType> {
        public Converter() {
            super(ContentType.class);
        }
    }
}

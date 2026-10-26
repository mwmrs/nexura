package de.mwmrs.nexura.core.term;

import de.mwmrs.nexura.core.persistence.LowercaseEnumConverter;

public enum Taxonomy {
    CATEGORY,
    TAG;

    public static class Converter extends LowercaseEnumConverter<Taxonomy> {
        public Converter() {
            super(Taxonomy.class);
        }
    }
}

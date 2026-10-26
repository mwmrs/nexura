package de.mwmrs.nexura.core.content;

import de.mwmrs.nexura.core.persistence.LowercaseEnumConverter;

/** Workflow status (SPEC §5.2). New content is a draft. */
public enum ContentStatus {
    DRAFT,
    PENDING,
    SCHEDULED,
    PUBLISHED,
    TRASH;

    public static class Converter extends LowercaseEnumConverter<ContentStatus> {
        public Converter() {
            super(ContentStatus.class);
        }
    }
}

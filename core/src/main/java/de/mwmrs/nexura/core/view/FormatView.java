package de.mwmrs.nexura.core.view;

import de.mwmrs.nexura.core.content.ContentFormat;
import io.quarkus.qute.TemplateData;

/**
 * The journalistic format of a post (SPEC §5.2): {@code code} for CSS classes
 * ({@code breaking}, {@code commentary}, …), {@code label} for display ("Eilmeldung", …).
 */
@TemplateData
public record FormatView(String code, String label) {

    /** Null for posts without a format. */
    static FormatView of(ContentFormat format) {
        return format == null ? null : new FormatView(format.code(), format.label());
    }
}

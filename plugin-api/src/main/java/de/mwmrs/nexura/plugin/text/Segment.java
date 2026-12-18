package de.mwmrs.nexura.plugin.text;

/**
 * Text, or an {@code http(s)} link if {@code href} is set; templates escape both. {@code strong}
 * and {@code em} mark bold and italic text of {@link Markup}; plain text has neither.
 */
public record Segment(String text, String href, boolean strong, boolean em) {

    /** Plain text or a link, without emphasis. */
    public Segment(String text, String href) {
        this(text, href, false, false);
    }
}

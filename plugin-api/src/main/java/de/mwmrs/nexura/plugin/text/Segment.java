package de.mwmrs.nexura.plugin.text;

/** Text, or an {@code http(s)} link if {@code href} is set; templates escape both. */
public record Segment(String text, String href) {
}

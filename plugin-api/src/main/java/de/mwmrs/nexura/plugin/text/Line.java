package de.mwmrs.nexura.plugin.text;

import java.util.List;

/** A line of a paragraph. */
public record Line(List<Segment> segments) {
}

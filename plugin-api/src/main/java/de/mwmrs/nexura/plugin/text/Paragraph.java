package de.mwmrs.nexura.plugin.text;

import java.util.List;

/** A paragraph of plain text: lines separated by single line breaks. */
public record Paragraph(List<Line> lines) {
}

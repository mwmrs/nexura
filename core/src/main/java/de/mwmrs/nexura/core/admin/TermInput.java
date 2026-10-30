package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.term.Taxonomy;

/**
 * The editable fields of a category or tag. An update replaces the term; {@code taxonomy} cannot
 * change. An empty {@code slug} is derived from the name on create and kept on update;
 * {@code description} and {@code parentId} are cleared when omitted. Only categories have a parent.
 */
public record TermInput(Taxonomy taxonomy, String name, String slug, String description, Long parentId) {
}

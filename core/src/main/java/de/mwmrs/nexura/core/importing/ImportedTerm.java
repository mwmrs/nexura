package de.mwmrs.nexura.core.importing;

import de.mwmrs.nexura.core.term.Taxonomy;

/**
 * A category or tag as read from the source, already mapped to Nexura's model.
 *
 * @param slug     a valid slug ({@code Slugs.isValid}); made unique if another imported term has it
 * @param parentId Nexura ID of the parent category (imported before), or null
 */
public record ImportedTerm(
        String sourceId,
        Taxonomy taxonomy,
        String name,
        String slug,
        String description,
        Long parentId) {
}

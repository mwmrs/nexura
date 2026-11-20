package de.mwmrs.nexura.importer.wp;

/**
 * A category or tag: a row of {@code wp_term_taxonomy} with its {@code wp_terms} row.
 *
 * @param taxonomyId {@code term_taxonomy_id}, the ID posts refer to (used as source ID)
 * @param termId     {@code term_id}
 * @param taxonomy   {@code category} or {@code post_tag}
 * @param parent     {@code term_id} of the parent term, 0 for none
 */
public record WpTerm(
        long taxonomyId,
        long termId,
        String taxonomy,
        String name,
        String slug,
        String description,
        long parent) {
}

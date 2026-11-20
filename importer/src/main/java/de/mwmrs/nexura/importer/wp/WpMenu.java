package de.mwmrs.nexura.importer.wp;

import java.util.List;

/**
 * A classic menu: a {@code nav_menu} term with its {@code nav_menu_item} posts.
 *
 * @param termId {@code term_id}, the ID {@code nav_menu_locations} refers to (used as source ID)
 * @param items  ordered by {@code menu_order}
 */
public record WpMenu(long termId, String name, List<WpMenuItem> items) {
}

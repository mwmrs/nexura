package de.mwmrs.nexura.importer.wp;

/**
 * A {@code nav_menu_item} post with its {@code _menu_item_*} meta.
 *
 * @param title    {@code post_title}; empty means "title of the target"
 * @param parent   {@code _menu_item_menu_item_parent}: ID of the parent item, 0 for top level
 * @param type     {@code _menu_item_type}: {@code post_type}, {@code taxonomy}, {@code custom} …
 * @param object   {@code _menu_item_object}: {@code page}, {@code post}, {@code category}, {@code post_tag}, {@code custom} …
 * @param objectId {@code _menu_item_object_id}: post ID or {@code term_id}
 * @param url      {@code _menu_item_url}, for custom links
 * @param target   {@code _menu_item_target}, {@code _blank} for a new tab
 */
public record WpMenuItem(
        long id,
        String title,
        int menuOrder,
        long parent,
        String type,
        String object,
        long objectId,
        String url,
        String target) {
}

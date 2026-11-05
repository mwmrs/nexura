package de.mwmrs.nexura.core.admin;

import java.util.List;

/**
 * A menu as the admin saves it: always as a whole, the items replace the stored ones (SPEC §14).
 * An empty {@code location} leaves the menu unassigned.
 */
public record MenuInput(String name, String location, List<MenuItemInput> items) {
}

package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.menu.MenuItem.TargetType;
import java.util.List;

/**
 * One menu item with its children, in display order. {@code targetId} is set for content and
 * terms, {@code url} for links.
 */
public record MenuItemInput(String label, TargetType targetType, Long targetId, String url, Boolean openInNewTab,
        List<MenuItemInput> children) {
}

package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.menu.MenuItem.TargetType;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * One menu item for the admin.
 *
 * @param target what {@code targetId} points to; null for links
 */
public record MenuItemDetail(@NotNull String label, @NotNull TargetType targetType, Long targetId, String url,
        @NotNull Boolean openInNewTab, MenuTarget target, @NotNull List<MenuItemDetail> children) {
}

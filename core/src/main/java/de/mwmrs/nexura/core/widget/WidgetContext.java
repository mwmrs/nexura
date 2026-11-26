package de.mwmrs.nexura.core.widget;

import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.setting.SiteSettings;

/**
 * Request context for widget data: who is looking, the site settings, the current path and the
 * posts that {@code unique} widgets have already shown on this page.
 */
public record WidgetContext(Viewer viewer, SiteSettings site, String currentPath, ShownPosts shown) {

    public WidgetContext(Viewer viewer, SiteSettings site, String currentPath) {
        this(viewer, site, currentPath, new ShownPosts());
    }
}

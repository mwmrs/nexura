package de.mwmrs.nexura.core.widget;

import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.setting.SiteSettings;

/** Request context for widget data: who is looking, the site settings and the current path. */
public record WidgetContext(Viewer viewer, SiteSettings site, String currentPath) {
}

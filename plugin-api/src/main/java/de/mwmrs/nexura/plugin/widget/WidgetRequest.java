package de.mwmrs.nexura.plugin.widget;

import de.mwmrs.nexura.plugin.PluginViewer;

/** The page a widget is rendered on. */
public record WidgetRequest(PluginViewer viewer, String currentPath) {
}

package de.mwmrs.nexura.plugin;

/**
 * A page of the public site being rendered.
 *
 * @param path     the request path, e.g. {@code /2026/11/hello}
 * @param template the template chosen from the hierarchy, e.g. {@code single}
 * @param viewer   who is looking
 * @param content  the post or page of a single view, otherwise null
 */
public record PageContext(String path, String template, PluginViewer viewer, ContentRef content) {
}

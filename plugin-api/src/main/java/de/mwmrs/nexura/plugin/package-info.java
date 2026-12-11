/**
 * Public API for Nexura build-time plugins (SPEC §12).
 *
 * <p>Everything in this package and its subpackages is a stable contract: changes must stay
 * backwards compatible within a major version. This module must not depend on any other
 * Nexura module. Plugins depend on this module only, never on {@code core} directly.
 *
 * <p>A plugin is a Maven module with the descriptor {@code META-INF/nexura-plugin.json} and a
 * Jandex index. Its classes live in {@code de.mwmrs.nexura.plugins.<id without hyphens>}; the
 * application assigns every bean to a plugin by that package. Extension points are CDI beans
 * implementing {@link ContentAnalyzer}, {@link ContentDataContributor},
 * {@link TemplateDataContributor}, {@link ContentRenderFilter} or
 * {@link de.mwmrs.nexura.plugin.widget.WidgetType}, and observers of the events in
 * {@link de.mwmrs.nexura.plugin.event} qualified with {@link ForPlugin}. While a plugin is
 * disabled, none of them is called.
 *
 * <p>The application provides services that plugins inject: {@link PluginSettings},
 * {@link Visitor}, {@link SiteSettingsInfo}, {@link SiteCache},
 * {@link de.mwmrs.nexura.plugin.content.ContentAccess} and the form building blocks in
 * {@link de.mwmrs.nexura.plugin.security}. {@link de.mwmrs.nexura.plugin.text} splits plain text
 * for safe output.
 */
package de.mwmrs.nexura.plugin;

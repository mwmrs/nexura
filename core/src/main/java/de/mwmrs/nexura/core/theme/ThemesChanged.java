package de.mwmrs.nexura.core.theme;

/**
 * CDI event: the active theme or the settings of a theme changed. {@link ThemeRegistry} reloads
 * the active theme after commit and empties the render cache.
 */
public record ThemesChanged(String theme) {
}

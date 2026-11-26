package de.mwmrs.nexura.core.widget;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a theme declares that widget settings may refer to: its menu locations and the extra
 * display styles per widget type ({@code widgetStyles} in {@code theme.json}).
 */
public record ThemeFacts(Set<String> menuLocations, Map<String, Set<String>> widgetStyles) {

    public ThemeFacts {
        menuLocations = Set.copyOf(menuLocations);
        widgetStyles = Map.copyOf(widgetStyles);
    }

    /** Checks {@code settings.style} against the styles every theme supports plus the theme's own. */
    public List<String> checkStyle(String type, Set<String> builtIn, Map<String, Object> settings) {
        Object style = settings.get("style");
        if (builtIn.contains(style) || widgetStyles.getOrDefault(type, Set.of()).contains(style)) {
            return List.of();
        }
        return List.of("style: '" + style + "' is neither built in nor declared in widgetStyles." + type);
    }
}

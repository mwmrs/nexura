package de.mwmrs.nexura.core.theme;

import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Map;

/**
 * The active theme as the admin sees it: the layout variants it offers per content type
 * (SPEC §10.6) and its menu locations, in the order of {@code theme.json}.
 */
public record ActiveTheme(@NotNull String name, @NotNull String title, @NotNull List<Layout> postLayouts,
        @NotNull List<Layout> pageLayouts, @NotNull List<MenuLocation> menuLocations) {

    public record Layout(@NotNull String name, @NotNull String label) {
    }

    public record MenuLocation(@NotNull String name, @NotNull String label) {
    }

    public static ActiveTheme of(Theme theme) {
        return new ActiveTheme(theme.name(), theme.title(), layouts(theme, "post"), layouts(theme, "page"),
                theme.menuLocations().entrySet().stream()
                        .map(entry -> new MenuLocation(entry.getKey(), entry.getValue()))
                        .toList());
    }

    private static List<Layout> layouts(Theme theme, String contentType) {
        return theme.layouts().getOrDefault(contentType, Map.of()).entrySet().stream()
                .map(entry -> new Layout(entry.getKey(), entry.getValue()))
                .toList();
    }
}

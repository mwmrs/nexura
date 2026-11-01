package de.mwmrs.nexura.core.theme;

import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Map;

/**
 * The active theme as the editor sees it: the layout variants it offers per content type
 * (SPEC §10.6), in the order of {@code theme.json}.
 */
public record ActiveTheme(@NotNull String name, @NotNull String title, @NotNull List<Layout> postLayouts,
        @NotNull List<Layout> pageLayouts) {

    public record Layout(@NotNull String name, @NotNull String label) {
    }

    public static ActiveTheme of(Theme theme) {
        return new ActiveTheme(theme.name(), theme.title(), layouts(theme, "post"), layouts(theme, "page"));
    }

    private static List<Layout> layouts(Theme theme, String contentType) {
        return theme.layouts().getOrDefault(contentType, Map.of()).entrySet().stream()
                .map(entry -> new Layout(entry.getKey(), entry.getValue()))
                .toList();
    }
}

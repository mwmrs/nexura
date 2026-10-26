package de.mwmrs.nexura.core.view;

import io.quarkus.qute.TemplateData;
import java.util.Map;

/**
 * The active theme (SPEC §10.5). {@code assets} is the URL prefix of the theme assets,
 * {@code stylesheet} the URL of the built stylesheet.
 */
@TemplateData
public record ThemeView(String name, String version, String assets, String stylesheet, Map<String, Object> settings) {

    public ThemeView {
        settings = Map.copyOf(settings);
    }
}

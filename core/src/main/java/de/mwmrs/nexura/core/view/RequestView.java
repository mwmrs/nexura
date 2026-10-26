package de.mwmrs.nexura.core.view;

import io.quarkus.qute.TemplateData;

/** The current request: only the path, never headers or cookies. */
@TemplateData
public record RequestView(String path) {
}

package de.mwmrs.nexura.core.view;

import io.quarkus.qute.TemplateData;

@TemplateData
public record AuthorView(String name, String url) {
}

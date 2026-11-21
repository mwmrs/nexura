package de.mwmrs.nexura.core.view;

import de.mwmrs.nexura.core.media.ImageView;
import io.quarkus.qute.TemplateData;

/** An author with the author page; {@code photo} is the author photo, null without a public one. */
@TemplateData
public record AuthorView(String name, String url, ImageView photo) {
}

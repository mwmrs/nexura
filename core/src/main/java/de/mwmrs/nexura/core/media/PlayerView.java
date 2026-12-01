package de.mwmrs.nexura.core.media;

import io.quarkus.qute.TemplateData;

/** An audio or video file for templates (SPEC §10.5); {@code src} points to {@code /media/…}. */
@TemplateData
public record PlayerView(String src, String mimeType) {
}

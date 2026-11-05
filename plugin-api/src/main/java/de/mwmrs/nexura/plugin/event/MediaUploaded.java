package de.mwmrs.nexura.plugin.event;

import java.util.UUID;

/** A new medium was stored; duplicates of an existing medium do not count. */
public record MediaUploaded(long id, UUID publicId, String mimeType) {
}

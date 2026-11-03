package de.mwmrs.nexura.core.admin;

/** The stored medium; {@code created} is false if an identical file the uploader may see was returned. */
public record UploadResult(MediaDetail media, boolean created) {
}

package de.mwmrs.nexura.core.media;

import com.fasterxml.jackson.annotation.JsonValue;
import jakarta.persistence.AttributeConverter;
import java.util.List;
import java.util.stream.Stream;

/**
 * The accepted file types (SPEC §11), recognised by their signature, never by name or client
 * header. Images are re-encoded in their own format; everything else is stored unchanged.
 */
public enum MediaFormat {
    JPEG("image/jpeg", "jpg", "jpegload_source", "fail_on=truncated", ".jpg[keep=none,Q=90]"),
    PNG("image/png", "png", "pngload_source", "fail_on=truncated", ".png[keep=none]"),
    /** Only the first frame of an animation is kept. */
    GIF("image/gif", "gif", "gifload_source", "fail_on=truncated,n=1", ".gif[keep=none]"),
    WEBP("image/webp", "webp", "webpload_source", "fail_on=truncated", ".webp[keep=none,Q=90]"),
    PDF("application/pdf", "pdf", MediaKind.PDF),
    MP3("audio/mpeg", "mp3", MediaKind.AUDIO),
    M4A("audio/mp4", "m4a", MediaKind.AUDIO),
    MP4("video/mp4", "mp4", MediaKind.VIDEO),
    WEBM("video/webm", "webm", MediaKind.VIDEO);

    private final String mimeType;
    private final String extension;
    private final MediaKind kind;
    private final String loader;
    private final String loadOptions;
    private final String saveTarget;

    MediaFormat(String mimeType, String extension, String loader, String loadOptions, String saveTarget) {
        this.kind = MediaKind.IMAGE;
        this.mimeType = mimeType;
        this.extension = extension;
        this.loader = loader;
        this.loadOptions = loadOptions;
        this.saveTarget = saveTarget;
    }

    /** A type that is stored unchanged. */
    MediaFormat(String mimeType, String extension, MediaKind kind) {
        this.kind = kind;
        this.mimeType = mimeType;
        this.extension = extension;
        this.loader = null;
        this.loadOptions = null;
        this.saveTarget = null;
    }

    @JsonValue
    public String mimeType() {
        return mimeType;
    }

    /** File extension of the stored original. */
    public String extension() {
        return extension;
    }

    public boolean isImage() {
        return kind == MediaKind.IMAGE;
    }

    public MediaKind kind() {
        return kind;
    }

    /** Audio or video: delivered in parts ({@code Range}), never held in memory as a whole. */
    public boolean isPlayable() {
        return kind == MediaKind.AUDIO || kind == MediaKind.VIDEO;
    }

    public static List<MediaFormat> of(MediaKind kind) {
        return Stream.of(values()).filter(format -> format.kind == kind).toList();
    }

    /** The libvips loader that must recognise the file, as {@code vipsheader} reports it. */
    String loader() {
        return loader;
    }

    String loadOptions() {
        return loadOptions;
    }

    /** Output of the re-encoding: format and save options, without any metadata. */
    String saveTarget() {
        return saveTarget;
    }

    public static MediaFormat ofMimeType(String mimeType) {
        for (MediaFormat format : values()) {
            if (format.mimeType.equals(mimeType)) {
                return format;
            }
        }
        throw new IllegalArgumentException("Unknown media type " + mimeType);
    }

    /** Stored as the MIME type in {@code media.mime_type}. */
    public static class Converter implements AttributeConverter<MediaFormat, String> {

        @Override
        public String convertToDatabaseColumn(MediaFormat format) {
            return format == null ? null : format.mimeType;
        }

        @Override
        public MediaFormat convertToEntityAttribute(String mimeType) {
            return mimeType == null ? null : ofMimeType(mimeType);
        }
    }
}

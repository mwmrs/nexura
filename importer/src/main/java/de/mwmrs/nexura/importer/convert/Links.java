package de.mwmrs.nexura.importer.convert;

import de.mwmrs.nexura.core.media.MediaKind;
import java.util.Optional;
import java.util.UUID;

/** How the converter resolves media and addresses of the old site (SPEC §16.3). */
public interface Links {

    /** What a URL into {@code wp-content/uploads} or a {@code --wp-extra-dir} resolves to. */
    sealed interface Upload {
        /** Not a file of the old site. */
        record None() implements Upload {
        }

        /** An imported medium. */
        record Imported(UUID publicId, String path, MediaKind kind) implements Upload {

            public boolean image() {
                return kind == MediaKind.IMAGE;
            }

            public boolean playable() {
                return kind == MediaKind.AUDIO || kind == MediaKind.VIDEO;
            }
        }

        /** A file that was not imported (missing, rejected). */
        record Skipped(String filename, String reason) implements Upload {
        }
    }

    /** The medium imported from a WordPress attachment ID. */
    Optional<Upload.Imported> attachment(long attachmentId);

    /** The image imported from a WordPress attachment ID. */
    default Optional<UUID> image(long attachmentId) {
        return attachment(attachmentId).filter(Upload.Imported::image).map(Upload.Imported::publicId);
    }

    Upload upload(String url);

    /** Own addresses (old domain and {@code base-url}) as paths; other URLs unchanged. */
    String relativize(String url);

    /** True if the URL points to the old site or to {@code base-url}. */
    boolean isOwn(String url);
}

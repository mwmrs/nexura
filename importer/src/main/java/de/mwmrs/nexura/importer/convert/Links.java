package de.mwmrs.nexura.importer.convert;

import java.util.Optional;
import java.util.UUID;

/** How the converter resolves media and addresses of the old site (SPEC §16.3). */
public interface Links {

    /** What a URL into {@code wp-content/uploads} resolves to. */
    sealed interface Upload {
        /** Not an uploads URL of the old site. */
        record None() implements Upload {
        }

        /** An imported medium. */
        record Imported(UUID publicId, String path, boolean image) implements Upload {
        }

        /** A file that was not imported (audio, video, missing, rejected). */
        record Skipped(String filename, String reason) implements Upload {
        }
    }

    /** The medium imported from a WordPress attachment ID. */
    Optional<UUID> image(long attachmentId);

    Upload upload(String url);

    /** Own addresses (old domain and {@code base-url}) as paths; other URLs unchanged. */
    String relativize(String url);

    /** True if the URL points to the old site or to {@code base-url}. */
    boolean isOwn(String url);
}

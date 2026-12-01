package de.mwmrs.nexura.core.media;

import de.mwmrs.nexura.core.config.NexuraConfig;
import de.mwmrs.nexura.core.media.UnusableFileException.Reason;
import jakarta.enterprise.context.ApplicationScoped;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Checks and prepares a file for the media library (SPEC §11): size limit, type from the magic
 * bytes only ({@link FileSignature}), images re-encoded by {@link ImageProcessor}. Shared by the
 * upload ({@code MediaManager}) and the importer. Re-encoding is slow: call it outside any
 * transaction.
 */
@ApplicationScoped
public class MediaIngest {

    /**
     * A checked file, ready to be stored.
     *
     * @param data the bytes to store (re-encoded for images, unchanged otherwise)
     */
    public record Prepared(MediaFormat format, byte[] data, Integer width, Integer height) {
    }

    private final ImageProcessor images;
    private final long maxUploadSize;

    MediaIngest(ImageProcessor images, NexuraConfig config) {
        this.images = images;
        this.maxUploadSize = config.media().maxUploadSize();
    }

    public long maxUploadSize() {
        return maxUploadSize;
    }

    /** @throws UnusableFileException if the file is too large, of an unsupported type or damaged */
    public Prepared prepare(byte[] data) {
        if (data.length > maxUploadSize) {
            throw new UnusableFileException(Reason.TOO_LARGE);
        }
        MediaFormat format = FileSignature.detect(data)
                .orElseThrow(() -> new UnusableFileException(Reason.UNSUPPORTED_TYPE));
        if (!format.isImage()) {
            return new Prepared(format, data, null, null);
        }
        ImageProcessor.Result image = images.process(format, data);
        return new Prepared(format, image.data(), image.width(), image.height());
    }

    /** Hex SHA-256 of the given bytes; media store it for the uploaded (not re-encoded) bytes. */
    public static String sha256(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}

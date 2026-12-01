package de.mwmrs.nexura.core.media;

import de.mwmrs.nexura.core.config.NexuraConfig;
import de.mwmrs.nexura.core.media.UnusableFileException.Reason;
import jakarta.enterprise.context.ApplicationScoped;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Checks and prepares a file for the media library (SPEC §11): size limit, type from the magic
 * bytes only ({@link FileSignature}), images re-encoded by {@link ImageProcessor}. Shared by the
 * upload ({@code MediaManager}) and the importer, which hands over files. Re-encoding is slow: call it outside any
 * transaction.
 */
@ApplicationScoped
public class MediaIngest {

    /**
     * A checked file, ready to be stored: its bytes, or for audio and video given as a file the file itself.
     *
     * @param data the bytes to store (re-encoded for images, unchanged otherwise); null with a {@code file}
     * @param file the file to store unchanged; null with {@code data}
     */
    public record Prepared(MediaFormat format, byte[] data, Path file, long size, Integer width, Integer height) {

        private static Prepared ofBytes(MediaFormat format, byte[] data, Integer width, Integer height) {
            return new Prepared(format, data, null, data.length, width, height);
        }
    }

    /** Enough for every signature. */
    private static final int HEAD = 64 * 1024;

    private final ImageProcessor images;
    private final long maxUploadSize;
    private final long maxAvSize;

    MediaIngest(ImageProcessor images, NexuraConfig config) {
        this.images = images;
        this.maxUploadSize = config.media().maxUploadSize();
        this.maxAvSize = config.media().maxAvSize();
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
            return Prepared.ofBytes(format, data, null, null);
        }
        ImageProcessor.Result image = images.process(format, data);
        return Prepared.ofBytes(format, image.data(), image.width(), image.height());
    }

    /**
     * Like {@link #prepare(byte[])} for a file. Audio and video have their own size limit and are
     * never read as a whole.
     */
    public Prepared prepare(Path file) throws IOException {
        long size = Files.size(file);
        byte[] head;
        try (InputStream in = Files.newInputStream(file)) {
            head = in.readNBytes(HEAD);
        }
        MediaFormat format = FileSignature.detect(head)
                .orElseThrow(() -> new UnusableFileException(Reason.UNSUPPORTED_TYPE));
        if (size > (format.isPlayable() ? maxAvSize : maxUploadSize)) {
            throw new UnusableFileException(Reason.TOO_LARGE);
        }
        return format.isPlayable() ? new Prepared(format, null, file, size, null, null)
                : prepare(Files.readAllBytes(file));
    }

    /** Hex SHA-256 of a file, read as a stream. */
    public static String sha256(Path file) throws IOException {
        MessageDigest digest = digest();
        try (InputStream in = Files.newInputStream(file)) {
            byte[] buffer = new byte[HEAD];
            for (int n = in.read(buffer); n >= 0; n = in.read(buffer)) {
                digest.update(buffer, 0, n);
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    /** Hex SHA-256 of the given bytes; media store it for the uploaded (not re-encoded) bytes. */
    public static String sha256(byte[] data) {
        return HexFormat.of().formatHex(digest().digest(data));
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}

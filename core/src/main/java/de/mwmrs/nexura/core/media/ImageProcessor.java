package de.mwmrs.nexura.core.media;

import de.mwmrs.nexura.core.config.NexuraConfig;
import de.mwmrs.nexura.core.media.UnusableFileException.Reason;
import jakarta.enterprise.context.ApplicationScoped;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * Re-encodes uploaded images with libvips (SPEC §11, §22.1): applies the EXIF orientation,
 * converts to sRGB and writes the image anew without any metadata, which drops EXIF, GPS, XMP,
 * ICC profiles and anything appended to the file. Before decoding, the header must come from the
 * loader that belongs to the signature, and the pixel count must be within the limit
 * (decompression bombs). At most {@code nexura.media.workers} calls run at the same time.
 */
@ApplicationScoped
public class ImageProcessor {

    /** Header only: {@code vipsheader} does not decode the pixels. */
    private static final String HEADER = "exec vipsheader -a stdin";
    /**
     * Colour management first (embedded profile → sRGB, CMYK included), then rotation; a fast PNG
     * carries the image from one process to the next.
     */
    private static final String ENCODE = "vips icc_transform \"stdin[$1]\" \".png[compression=1]\" srgb --embedded"
            + " | vips autorot stdin \"$2\"";
    /** Scales to the width ($2) and keeps the aspect ratio (the height is no bound); never enlarges. */
    private static final String VARIANT = "exec vips thumbnail_source \"[descriptor=0]\" \"$1\" \"$2\""
            + " --height 10000000 --size down";
    /** Fits width and height into a square of $2 pixels; never enlarges. */
    private static final String FIT = "exec vips thumbnail_source \"[descriptor=0]\" \"$1\" \"$2\""
            + " --height \"$2\" --size down";
    private static final long MAX_HEADER = 256 * 1024;

    /** The re-encoded image and its dimensions after rotation. */
    public record Result(byte[] data, int width, int height) {
    }

    private record Header(String loader, long width, long height) {
    }

    private final NexuraConfig.Media config;
    private final Vips vips;
    private final Semaphore workers;

    ImageProcessor(NexuraConfig config) {
        this.config = config.media();
        this.vips = new Vips(this.config);
        this.workers = new Semaphore(Math.max(1, this.config.workers()), true);
    }

    public Result process(MediaFormat format, byte[] data) {
        if (!format.isImage()) {
            throw new IllegalArgumentException(format + " is not an image");
        }
        acquire();
        try {
            Header header = header(data);
            if (!format.loader().equals(header.loader)) {
                throw new UnusableFileException(Reason.DAMAGED);
            }
            long maxPixels = format == MediaFormat.WEBP ? config.maxWebpPixels() : config.maxPixels();
            if (header.width * header.height > maxPixels) {
                throw new UnusableFileException(Reason.TOO_MANY_PIXELS);
            }
            // Re-encoding may grow a file a little, but never like this.
            Vips.Result encoded = vips.run(ENCODE, data, Math.max(4 * config.maxUploadSize(), 1 << 20),
                    format.loadOptions(), format.saveTarget());
            if (!encoded.ok() || encoded.stdout().length == 0) {
                throw new UnusableFileException(Reason.DAMAGED);
            }
            Header result = header(encoded.stdout());
            if (!format.loader().equals(result.loader)) {
                throw new IllegalStateException("vips wrote " + result.loader + " instead of " + format);
            }
            return new Result(encoded.stdout(), Math.toIntExact(result.width), Math.toIntExact(result.height));
        } finally {
            workers.release();
        }
    }

    /**
     * A WebP of the given width, never wider than the original. The input is a stored original,
     * which was re-encoded on upload, but it runs through the same sandbox.
     */
    public byte[] variant(byte[] original, int width) {
        acquire();
        try {
            Vips.Result result = vips.run(VARIANT, original, Math.max(4 * config.maxUploadSize(), 1 << 20),
                    ".webp[keep=none,Q=" + config.variantQuality() + "]", Integer.toString(width));
            if (!result.ok() || result.stdout().length == 0) {
                throw new IllegalStateException("vips could not create the variant w" + width);
            }
            return result.stdout();
        } finally {
            workers.release();
        }
    }

    /**
     * A WebP whose longer side is at most {@code box} pixels, for sending to the AI provider
     * (#101): never the original, and without metadata.
     */
    public byte[] fit(byte[] original, int box) {
        acquire();
        try {
            Vips.Result result = vips.run(FIT, original, Math.max(4 * config.maxUploadSize(), 1 << 20),
                    ".webp[keep=none,Q=" + config.variantQuality() + "]", Integer.toString(box));
            if (!result.ok() || result.stdout().length == 0) {
                throw new IllegalStateException("vips could not fit the image into " + box + " px");
            }
            return result.stdout();
        } finally {
            workers.release();
        }
    }

    private Header header(byte[] data) {
        Vips.Result result = vips.run(HEADER, data, MAX_HEADER);
        if (!result.ok()) {
            throw new UnusableFileException(Reason.DAMAGED);
        }
        Map<String, String> fields = new HashMap<>();
        for (String line : new String(result.stdout(), StandardCharsets.UTF_8).split("\n")) {
            int colon = line.indexOf(": ");
            if (colon > 0) {
                fields.putIfAbsent(line.substring(0, colon), line.substring(colon + 2).strip());
            }
        }
        try {
            long width = Long.parseLong(fields.get("width"));
            long height = Long.parseLong(fields.get("height"));
            if (width < 1 || height < 1) {
                throw new UnusableFileException(Reason.DAMAGED);
            }
            return new Header(fields.getOrDefault("vips-loader", ""), width, height);
        } catch (NumberFormatException e) {
            throw new UnusableFileException(Reason.DAMAGED);
        }
    }

    private void acquire() {
        try {
            if (!workers.tryAcquire(config.timeout().toMillis(), TimeUnit.MILLISECONDS)) {
                throw new MediaBusyException();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MediaBusyException();
        }
    }
}

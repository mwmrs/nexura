package de.mwmrs.nexura.core.media;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Optional;

/**
 * Recognises the accepted file types by their first bytes (SPEC §11). File name and the
 * client's content type are never consulted; everything else, SVG included, is rejected.
 */
public final class FileSignature {

    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
    private static final byte[] GIF87 = ascii("GIF87a");
    private static final byte[] GIF89 = ascii("GIF89a");
    private static final byte[] RIFF = ascii("RIFF");
    private static final byte[] WEBP = ascii("WEBP");
    private static final byte[] PDF = ascii("%PDF-");

    private FileSignature() {
    }

    public static Optional<MediaFormat> detect(byte[] data) {
        if (startsWith(data, 0, JPEG)) {
            return Optional.of(MediaFormat.JPEG);
        }
        if (startsWith(data, 0, PNG)) {
            return Optional.of(MediaFormat.PNG);
        }
        if (startsWith(data, 0, GIF87) || startsWith(data, 0, GIF89)) {
            return Optional.of(MediaFormat.GIF);
        }
        if (startsWith(data, 0, RIFF) && startsWith(data, 8, WEBP)) {
            return Optional.of(MediaFormat.WEBP);
        }
        // Readers accept a PDF header anywhere in the first KiB; we only accept it at the start.
        if (startsWith(data, 0, PDF)) {
            return Optional.of(MediaFormat.PDF);
        }
        return Optional.empty();
    }

    private static boolean startsWith(byte[] data, int offset, byte[] prefix) {
        return data.length >= offset + prefix.length
                && Arrays.equals(data, offset, offset + prefix.length, prefix, 0, prefix.length);
    }

    private static byte[] ascii(String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }
}

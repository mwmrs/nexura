package de.mwmrs.nexura.core.media;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Optional;
import java.util.Set;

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
    private static final byte[] ID3 = ascii("ID3");
    private static final byte[] FTYP = ascii("ftyp");
    private static final byte[] EBML = {0x1A, 0x45, (byte) 0xDF, (byte) 0xA3};
    private static final byte[] DOC_TYPE = {0x42, (byte) 0x82};
    private static final byte[] WEBM = ascii("webm");
    private static final int MAX_FTYP = 4096;
    private static final int MAX_EBML_HEADER = 1024;
    private static final Set<String> AUDIO_BRANDS = Set.of("M4A ", "M4B ");
    private static final Set<String> VIDEO_BRANDS = Set.of("isom", "iso2", "iso4", "iso5", "iso6", "mp41", "mp42",
            "avc1", "M4V ");
    private static final int[] KBITS_MPEG1 = {0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320};
    private static final int[] KBITS_MPEG2 = {0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160};
    private static final int[] SAMPLE_RATES = {44100, 48000, 32000};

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
        if (isMp3(data)) {
            return Optional.of(MediaFormat.MP3);
        }
        if (isWebm(data)) {
            return Optional.of(MediaFormat.WEBM);
        }
        return mp4(data);
    }

    /** An ISO base media file by its major brand. QuickTime ({@code qt}), AVIF and HEIC are not accepted. */
    private static Optional<MediaFormat> mp4(byte[] data) {
        if (data.length < 16 || !startsWith(data, 4, FTYP)) {
            return Optional.empty();
        }
        long size = uint32(data, 0);
        if (size < 16 || size > MAX_FTYP || size % 4 != 0) {
            return Optional.empty();
        }
        String brand = new String(data, 8, 4, StandardCharsets.US_ASCII);
        if (AUDIO_BRANDS.contains(brand)) {
            return Optional.of(MediaFormat.M4A);
        }
        return VIDEO_BRANDS.contains(brand) ? Optional.of(MediaFormat.MP4) : Optional.empty();
    }

    /** An EBML header whose DocType is {@code webm}; Matroska files are not accepted. */
    private static boolean isWebm(byte[] data) {
        if (!startsWith(data, 0, EBML)) {
            return false;
        }
        int[] position = {EBML.length};
        long headerSize = ebmlSize(data, position);
        if (headerSize <= 0 || headerSize > MAX_EBML_HEADER) {
            return false;
        }
        int end = (int) Math.min(data.length, position[0] + headerSize);
        while (position[0] + 2 < end) {
            boolean docType = startsWith(data, position[0], DOC_TYPE);
            int idLength = Integer.numberOfLeadingZeros(data[position[0]] & 0xff) - 23;
            if (idLength > 4) {
                return false;
            }
            position[0] += idLength;
            long size = ebmlSize(data, position);
            if (size < 0 || position[0] + size > end) {
                return false;
            }
            if (docType) {
                return size == WEBM.length && startsWith(data, position[0], WEBM);
            }
            position[0] += (int) size;
        }
        return false;
    }

    /** An EBML variable-length size; moves the position behind it. Negative if there is none. */
    private static long ebmlSize(byte[] data, int[] position) {
        if (position[0] >= data.length) {
            return -1;
        }
        int first = data[position[0]] & 0xff;
        int length = Integer.numberOfLeadingZeros(first) - 23;
        if (length > 8 || position[0] + length > data.length) {
            return -1;
        }
        long value = first & (0xff >> length);
        for (int i = 1; i < length; i++) {
            value = value << 8 | data[position[0] + i] & 0xff;
        }
        position[0] += length;
        return value;
    }

    /**
     * An ID3v2 tag or an MPEG Layer III frame. As four bytes are a weak signature, the next frame
     * must follow where the first one ends, unless the data ends before it.
     */
    private static boolean isMp3(byte[] data) {
        if (startsWith(data, 0, ID3)) {
            return data.length >= 10 && data[3] >= 2 && data[3] <= 4 && data[4] != (byte) 0xFF
                    && data[6] >= 0 && data[7] >= 0 && data[8] >= 0 && data[9] >= 0;
        }
        int length = mp3FrameLength(data, 0);
        return length > 0 && (data.length < length + 4 || mp3FrameLength(data, length) > 0);
    }

    /** Length of the Layer III frame at the offset, or 0 if there is none. */
    private static int mp3FrameLength(byte[] data, int offset) {
        if (data.length < offset + 4 || data[offset] != (byte) 0xFF || (data[offset + 1] & 0xE0) != 0xE0) {
            return 0;
        }
        int version = data[offset + 1] >> 3 & 3; // 3 = MPEG 1, 2 = MPEG 2, 0 = MPEG 2.5
        int layer = data[offset + 1] >> 1 & 3; // 1 = Layer III
        int bitrate = data[offset + 2] >> 4 & 15;
        int rate = data[offset + 2] >> 2 & 3;
        if (version == 1 || layer != 1 || bitrate == 0 || bitrate == 15 || rate == 3 || (data[offset + 3] & 3) == 2) {
            return 0;
        }
        int kbits = (version == 3 ? KBITS_MPEG1 : KBITS_MPEG2)[bitrate];
        int hertz = SAMPLE_RATES[rate] >> (version == 3 ? 0 : version == 2 ? 1 : 2);
        int padding = data[offset + 2] >> 1 & 1;
        return (version == 3 ? 144 : 72) * kbits * 1000 / hertz + padding;
    }

    private static long uint32(byte[] data, int offset) {
        return (data[offset] & 0xffL) << 24 | (data[offset + 1] & 0xff) << 16 | (data[offset + 2] & 0xff) << 8
                | data[offset + 3] & 0xff;
    }

    private static boolean startsWith(byte[] data, int offset, byte[] prefix) {
        return data.length >= offset + prefix.length
                && Arrays.equals(data, offset, offset + prefix.length, prefix, 0, prefix.length);
    }

    private static byte[] ascii(String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }
}

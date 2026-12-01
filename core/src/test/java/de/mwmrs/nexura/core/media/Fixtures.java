package de.mwmrs.nexura.core.media;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import javax.imageio.ImageIO;

/** Test files: small images from {@code src/test/resources/media} and crafted ones. */
public final class Fixtures {

    private static final AtomicInteger SEED = new AtomicInteger();

    private Fixtures() {
    }

    public static byte[] read(String name) throws IOException {
        try (InputStream in = Fixtures.class.getResourceAsStream("/media/" + name)) {
            if (in == null) {
                throw new IOException("No fixture " + name);
            }
            return in.readAllBytes();
        }
    }

    /** An opaque PNG of the given size that differs from every other one, so that no upload is a duplicate. */
    public static byte[] uniquePng(int width, int height) {
        int seed = SEED.incrementAndGet();
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                image.setRGB(x, y, ((x * 7 + seed) & 0xff) << 16 | ((y * 5) & 0xff) << 8 | (seed * 31 & 0xff));
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, "png", out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    /** {@link #pdf()} with a comment that makes it differ from every other one (no duplicate). */
    public static byte[] uniquePdf() {
        return (new String(pdf(), StandardCharsets.US_ASCII) + "% " + SEED.incrementAndGet() + "\n")
                .getBytes(StandardCharsets.US_ASCII);
    }

    /** A minimal one-page PDF. */
    public static byte[] pdf() {
        return ("%PDF-1.4\n1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj\n"
                + "2 0 obj<</Type/Pages/Kids[3 0 R]/Count 1>>endobj\n"
                + "3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 10 10]>>endobj\n"
                + "trailer<</Root 1 0 R>>\n%%EOF\n").getBytes(StandardCharsets.US_ASCII);
    }

    /**
     * A valid PNG that claims {@code width × height} pixels in a few hundred bytes: the header
     * of a decompression bomb. Its single row of image data is far too short, which only a
     * decoder would notice.
     */
    public static byte[] pngBomb(int width, int height) {
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        png.writeBytes(new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'});
        ByteBuffer header = ByteBuffer.allocate(13).putInt(width).putInt(height)
                .put((byte) 8).put((byte) 0).put((byte) 0).put((byte) 0).put((byte) 0);
        chunk(png, "IHDR", header.array());
        Deflater deflater = new Deflater();
        deflater.setInput(new byte[1024]);
        deflater.finish();
        byte[] compressed = new byte[1024];
        int length = deflater.deflate(compressed);
        byte[] data = new byte[length];
        System.arraycopy(compressed, 0, data, 0, length);
        chunk(png, "IDAT", data);
        chunk(png, "IEND", new byte[0]);
        return png.toByteArray();
    }

    /** An MP3 of silent-looking frames (MPEG 1 Layer III, 128 kbit/s, 44.1 kHz) of at least the given size. */
    public static byte[] uniqueMp3(int size) {
        int frame = 417;
        byte[] data = new byte[(size + frame - 1) / frame * frame];
        for (int i = 0; i < data.length; i++) {
            data[i] = (byte) (i * 31 + i / 256);
        }
        for (int i = 0; i < data.length; i += frame) {
            System.arraycopy(new byte[] {(byte) 0xFF, (byte) 0xFB, (byte) 0x90, 0}, 0, data, i, 4);
        }
        ByteBuffer.wrap(data).putInt(100, SEED.incrementAndGet());
        return data;
    }

    /** The start of an ISO base media file with the given major brand. */
    public static byte[] mp4(String brand) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(ByteBuffer.allocate(4).putInt(20).array());
        out.writeBytes(("ftyp" + brand).getBytes(StandardCharsets.US_ASCII));
        out.writeBytes(new byte[4]);
        out.writeBytes(brand.getBytes(StandardCharsets.US_ASCII));
        out.writeBytes(ByteBuffer.allocate(12).putInt(12).put("mdat".getBytes(StandardCharsets.US_ASCII))
                .putInt(SEED.incrementAndGet()).array());
        return out.toByteArray();
    }

    /** An EBML header with the given DocType. */
    public static byte[] ebml(String docType) {
        byte[] type = docType.getBytes(StandardCharsets.US_ASCII);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(new byte[] {0x1A, 0x45, (byte) 0xDF, (byte) 0xA3, (byte) (0x80 | 4 + 3 + type.length)});
        out.writeBytes(new byte[] {0x42, (byte) 0x86, (byte) 0x81, 1}); // EBMLVersion
        out.writeBytes(new byte[] {0x42, (byte) 0x82, (byte) (0x80 | type.length)});
        out.writeBytes(type);
        out.writeBytes(ByteBuffer.allocate(8).putInt(SEED.incrementAndGet()).array());
        return out.toByteArray();
    }

    /** The first {@code length} bytes. */
    public static byte[] truncated(byte[] data, int length) {
        byte[] head = new byte[length];
        System.arraycopy(data, 0, head, 0, length);
        return head;
    }

    /** The image with HTML and a ZIP signature appended: a polyglot. */
    public static byte[] polyglot(byte[] image) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(image);
        out.writeBytes("<html><script>alert(document.cookie)</script></html>PK\u0003\u0004payload"
                .getBytes(StandardCharsets.ISO_8859_1));
        return out.toByteArray();
    }

    private static void chunk(ByteArrayOutputStream out, String type, byte[] data) {
        byte[] name = type.getBytes(StandardCharsets.US_ASCII);
        out.writeBytes(ByteBuffer.allocate(4).putInt(data.length).array());
        out.writeBytes(name);
        out.writeBytes(data);
        CRC32 crc = new CRC32();
        crc.update(name);
        crc.update(data);
        out.writeBytes(ByteBuffer.allocate(4).putInt((int) crc.getValue()).array());
    }
}

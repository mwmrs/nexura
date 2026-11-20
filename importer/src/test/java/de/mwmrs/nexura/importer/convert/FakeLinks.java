package de.mwmrs.nexura.importer.convert;

import de.mwmrs.nexura.core.link.SiteUrls;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Links for converter tests: attachments 10 and 11 are images, 12 a PDF; old site famz.test. */
final class FakeLinks implements Links {

    static final UUID IMAGE_10 = UUID.fromString("00000000-0000-4000-8000-000000000010");
    static final UUID IMAGE_11 = UUID.fromString("00000000-0000-4000-8000-000000000011");
    static final UUID PDF_12 = UUID.fromString("00000000-0000-4000-8000-000000000012");
    static final List<String> ORIGINS = List.of("https://famz.test", "https://nexura.test");
    private static final Map<String, Long> FILES = Map.of("2024/05/foto.jpg", 10L, "2024/05/bild.png", 11L,
            "2024/05/flyer.pdf", 12L);

    @Override
    public Optional<UUID> image(long attachmentId) {
        return attachmentId == 10 ? Optional.of(IMAGE_10) : attachmentId == 11 ? Optional.of(IMAGE_11) : Optional.empty();
    }

    @Override
    public Upload upload(String url) {
        int at = url.indexOf("/wp-content/uploads/");
        if (at < 0 || !(url.startsWith("/") || isOwn(url))) {
            return new Upload.None();
        }
        String file = url.substring(at + "/wp-content/uploads/".length()).replaceAll("-[0-9]+x[0-9]+(\\.[a-z]+)$", "$1");
        Long id = FILES.get(file);
        if (id == null) {
            return new Upload.Skipped(file.substring(file.lastIndexOf('/') + 1),
                    file.endsWith(".mp3") ? "Audio" : "nicht vorhanden");
        }
        UUID publicId = id == 10 ? IMAGE_10 : id == 11 ? IMAGE_11 : PDF_12;
        return new Upload.Imported(publicId, "/media/" + publicId + "/original." + (id == 12 ? "pdf" : "webp"), id != 12);
    }

    @Override
    public String relativize(String url) {
        return SiteUrls.relativize(url, ORIGINS);
    }

    @Override
    public boolean isOwn(String url) {
        return !relativize(url).equals(url);
    }
}

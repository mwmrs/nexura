package de.mwmrs.nexura.importer.convert;

import de.mwmrs.nexura.core.link.SiteUrls;
import de.mwmrs.nexura.core.media.MediaKind;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Links for converter tests: attachments 10 and 11 are images, 12 a PDF, 13 audio, 14 a video; old site famz.test. */
final class FakeLinks implements Links {

    static final UUID IMAGE_10 = UUID.fromString("00000000-0000-4000-8000-000000000010");
    static final UUID IMAGE_11 = UUID.fromString("00000000-0000-4000-8000-000000000011");
    static final UUID PDF_12 = UUID.fromString("00000000-0000-4000-8000-000000000012");
    static final UUID AUDIO_13 = UUID.fromString("00000000-0000-4000-8000-000000000013");
    static final UUID VIDEO_14 = UUID.fromString("00000000-0000-4000-8000-000000000014");
    static final List<String> ORIGINS = List.of("https://famz.test", "https://nexura.test");
    private static final Map<String, Long> FILES = Map.of("2024/05/foto.jpg", 10L, "2024/05/bild.png", 11L,
            "2024/05/flyer.pdf", 12L, "2024/05/ton.mp3", 13L, "2024/05/film.mp4", 14L);

    @Override
    public Optional<Upload.Imported> attachment(long attachmentId) {
        return switch ((int) attachmentId) {
            case 10 -> Optional.of(imported(IMAGE_10, "webp", MediaKind.IMAGE));
            case 11 -> Optional.of(imported(IMAGE_11, "webp", MediaKind.IMAGE));
            case 12 -> Optional.of(imported(PDF_12, "pdf", MediaKind.PDF));
            case 13 -> Optional.of(imported(AUDIO_13, "mp3", MediaKind.AUDIO));
            case 14 -> Optional.of(imported(VIDEO_14, "mp4", MediaKind.VIDEO));
            default -> Optional.empty();
        };
    }

    private static Upload.Imported imported(UUID id, String extension, MediaKind kind) {
        return new Upload.Imported(id, "/media/" + id + "/original." + extension, kind);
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
        return attachment(id).orElseThrow();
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

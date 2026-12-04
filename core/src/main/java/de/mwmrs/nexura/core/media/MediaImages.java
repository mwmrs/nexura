package de.mwmrs.nexura.core.media;

import de.mwmrs.nexura.core.config.NexuraConfig;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.StringJoiner;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Images, audio and video for rendering (SPEC §11): looks up the media of a document in one query
 * and builds their URLs and {@code srcset}. Access is not checked here: whoever sees the content sees its
 * images, and {@link MediaDelivery} decides when the browser fetches them. Deleted media
 * are left out, and everything but images where only images make sense.
 */
@ApplicationScoped
public class MediaImages {

    /** The {@code src} for browsers without {@code srcset} support: no wider than this. */
    static final int FALLBACK_WIDTH = 1280;

    private static final List<MediaFormat> IMAGES = MediaFormat.of(MediaKind.IMAGE);

    private final EntityManager entityManager;
    private final List<Integer> widths;

    MediaImages(EntityManager entityManager, NexuraConfig config) {
        this.entityManager = entityManager;
        this.widths = config.media().widths().stream().sorted().toList();
    }

    /** The media a document shows, in one query. */
    public DocumentMedia ofDocument(Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return DocumentMedia.NONE;
        }
        Map<UUID, ImageView> images = new HashMap<>();
        Map<UUID, PlayerView> audio = new HashMap<>();
        Map<UUID, PlayerView> video = new HashMap<>();
        entityManager.createQuery("from Media m where m.publicId in :ids and m.deletedAt is null", Media.class)
                .setParameter("ids", ids)
                .getResultStream()
                .forEach(m -> {
                    switch (m.format.kind()) {
                        case IMAGE -> images.put(m.publicId, view(m));
                        case AUDIO -> audio.put(m.publicId, player(m));
                        case VIDEO -> video.put(m.publicId, player(m));
                        case PDF -> {
                            // only linked
                        }
                    }
                });
        return new DocumentMedia(images, audio, video);
    }

    /** Like {@link #byId}, but only public images: for pictures on public pages such as author photos. */
    public Map<Long, ImageView> publicById(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return entityManager.createQuery("from Media m where m.id in :ids and m.deletedAt is null"
                        + " and m.format in :images and m.visibility = :public", Media.class)
                .setParameter("ids", ids)
                .setParameter("images", IMAGES)
                .setParameter("public", MediaVisibility.PUBLIC)
                .getResultStream()
                .collect(Collectors.toMap(m -> m.id, this::view));
    }

    public Map<Long, ImageView> byId(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return entityManager.createQuery("from Media m where m.id in :ids and m.deletedAt is null"
                        + " and m.format in :images", Media.class)
                .setParameter("ids", ids)
                .setParameter("images", IMAGES)
                .getResultStream()
                .collect(Collectors.toMap(m -> m.id, this::view));
    }

    /**
     * The original of a public, not deleted image as link preview; empty for protected media,
     * PDFs and missing IDs (protected media would only show a broken preview elsewhere).
     */
    public Optional<ShareImage> shareable(long id) {
        return entityManager.createQuery("from Media m where m.id = :id and m.deletedAt is null"
                        + " and m.format in :images and m.visibility = :public", Media.class)
                .setParameter("id", id)
                .setParameter("images", IMAGES)
                .setParameter("public", MediaVisibility.PUBLIC)
                .getResultStream()
                .findFirst()
                .map(m -> new ShareImage(originalUrl(m), m.width, m.height, m.altText == null ? "" : m.altText));
    }

    /** Where the stored file is delivered (SPEC §11). */
    public static String originalUrl(Media media) {
        return base(media) + "original." + media.format.extension();
    }

    /** The narrowest variant for previews in the admin, the original if none is narrower; only for images. */
    public String thumbnailUrl(Media media) {
        if (!media.format.isImage()) {
            return null;
        }
        return !widths.isEmpty() && widths.getFirst() < media.width ? base(media) + "w" + widths.getFirst() + ".webp" : originalUrl(media);
    }

    private static String base(Media media) {
        return "/media/" + media.publicId + "/";
    }

    private static PlayerView player(Media media) {
        return new PlayerView(originalUrl(media), media.format.mimeType());
    }

    ImageView view(Media media) {
        String base = base(media);
        String original = originalUrl(media);
        String src = original;
        StringJoiner srcset = new StringJoiner(", ");
        for (int width : widths) {
            if (width < media.width) {
                String url = base + "w" + width + ".webp";
                srcset.add(url + " " + width + "w");
                if (width <= FALLBACK_WIDTH) {
                    src = url;
                }
            }
        }
        srcset.add(original + " " + media.width + "w");
        return new ImageView(src, srcset.toString(), media.width, media.height,
                media.altText == null ? "" : media.altText, media.altAi && media.altText != null);
    }
}

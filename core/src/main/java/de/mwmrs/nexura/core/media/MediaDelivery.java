package de.mwmrs.nexura.core.media;

import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.config.NexuraConfig;
import de.mwmrs.nexura.core.content.AccessControl;
import de.mwmrs.nexura.core.content.AccessControl.Condition;
import de.mwmrs.nexura.core.content.ContentStatus;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Delivers media under {@code /media/{publicId}/{variant}} (SPEC §11). Public media are open to
 * everyone. Protected media only to admins, editors, their uploader and viewers who may read a
 * live content item, or edit any content item, that refers to them ({@code content_media}). Both
 * are decided inside the query. Unknown, deleted and forbidden media answer alike.
 *
 * <p>Variants are WebP images of a fixed width, created on first request and kept in the bucket
 * next to the original; they never enlarge the original.
 */
@ApplicationScoped
public class MediaDelivery {

    private static final Pattern VARIANT = Pattern.compile("w([1-9][0-9]{1,4})\\.webp");

    /** What to send: the bytes and how they may be cached and shown. */
    public record File(byte[] data, MediaFormat format, MediaVisibility visibility, String etag,
            String filename) {

        /** Public media may be kept by shared caches for good; the URL of a variant never changes. */
        public boolean shareable() {
            return visibility == MediaVisibility.PUBLIC;
        }
    }

    private final EntityManager entityManager;
    private final AccessControl accessControl;
    private final MediaStorage storage;
    private final ImageProcessor images;
    private final List<Integer> widths;
    private final Clock clock;

    MediaDelivery(EntityManager entityManager, AccessControl accessControl, MediaStorage storage,
            ImageProcessor images, NexuraConfig config, Clock clock) {
        this.entityManager = entityManager;
        this.accessControl = accessControl;
        this.storage = storage;
        this.images = images;
        this.widths = List.copyOf(config.media().widths());
        this.clock = clock;
    }

    /**
     * The file for {@code original.{ext}} or {@code w{width}.webp}; empty if the medium does not
     * exist for the viewer or has no such variant.
     */
    public Optional<File> file(Viewer viewer, UUID publicId, String variant) {
        Optional<Media> found = find(viewer, publicId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        Media media = found.get();
        if (variant.equals("original." + media.format.extension())) {
            return storage.get(media.storageKey).map(data -> file(media, data, media.format, "original"));
        }
        Matcher matcher = VARIANT.matcher(variant);
        if (!matcher.matches() || !media.format.isImage()) {
            return Optional.empty();
        }
        int width = Integer.parseInt(matcher.group(1));
        if (!widths.contains(width) || width >= media.width) {
            return Optional.empty();
        }
        String key = MediaStorage.variantKey(media.publicId, width);
        Optional<byte[]> stored = storage.get(key);
        if (stored.isPresent()) {
            return Optional.of(file(media, stored.get(), MediaFormat.WEBP, "w" + width));
        }
        // Two requests at once create the same bytes; the second put overwrites the first.
        return storage.get(media.storageKey).map(original -> {
            byte[] data = images.variant(original, width);
            storage.put(key, data, MediaFormat.WEBP);
            return file(media, data, MediaFormat.WEBP, "w" + width);
        });
    }

    private Optional<Media> find(Viewer viewer, UUID publicId) {
        Condition deliverable = deliverable(viewer);
        return deliverable.bind(entityManager.createQuery("from Media m where m.publicId = :mId and "
                        + deliverable.hql(), Media.class))
                .setParameter("mId", publicId)
                .getResultStream()
                .findFirst();
    }

    /** The library rule plus every protected medium in content the viewer may see (SPEC §6.2). */
    Condition deliverable(Viewer viewer) {
        Condition library = MediaRules.libraryVisible(viewer);
        if (MediaRules.isManager(viewer)) {
            return library;
        }
        Condition live = new Condition("(c.status = :mdLive and c.publishedAt <= :mdNow)",
                Map.of("mdLive", ContentStatus.PUBLISHED, "mdNow", OffsetDateTime.now(clock)));
        Condition content = live.and(accessControl.readable(viewer, "c")).or(accessControl.writable(viewer, "c"));
        Map<String, Object> parameters = new HashMap<>(library.parameters());
        parameters.putAll(content.parameters());
        return new Condition("(" + library.hql() + " or (m.deletedAt is null and exists (select 1 from ContentMedia cm,"
                + " Content c where cm.mediaId = m.id and c.id = cm.contentId and " + content.hql() + ")))",
                parameters);
    }

    private static File file(Media media, byte[] data, MediaFormat format, String variant) {
        return new File(data, format, media.visibility, media.sha256.substring(0, 16) + "-" + variant,
                media.format == MediaFormat.PDF ? media.originalFilename : null);
    }
}

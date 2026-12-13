package de.mwmrs.nexura.core.media;

import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.config.NexuraConfig;
import de.mwmrs.nexura.core.content.AccessControl.Condition;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;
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

    /** Longest part of audio or video in one answer: small enough to hold it in memory. */
    public static final long MAX_PART = 4L << 20;

    /**
     * What to send and how it may be cached and shown. Audio and video carry no data; they are
     * read with {@link #part} and {@link #copyTo}.
     */
    public record File(byte[] data, String storageKey, long size, MediaFormat format, MediaVisibility visibility,
            String etag, String filename) {

        public boolean isStreamed() {
            return data == null;
        }

        /** Public media may be kept by shared caches for good; the URL of a variant never changes. */
        public boolean shareable() {
            return visibility == MediaVisibility.PUBLIC;
        }
    }

    private final EntityManager entityManager;
    private final MediaRules rules;
    private final MediaStorage storage;
    private final ImageProcessor images;
    private final List<Integer> widths;
    private final Semaphore streams;

    MediaDelivery(EntityManager entityManager, MediaRules rules, MediaStorage storage,
            ImageProcessor images, NexuraConfig config) {
        this.entityManager = entityManager;
        this.rules = rules;
        this.storage = storage;
        this.images = images;
        this.widths = List.copyOf(config.media().widths());
        this.streams = new Semaphore(config.media().maxStreams());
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
            if (media.format.isPlayable()) {
                return Optional.of(file(media, null, media.format, "original"));
            }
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

    /**
     * The original of an image that everyone may see, by its internal ID and whoever asks; empty if
     * it is deleted, protected or no image.
     */
    public Optional<File> publicImage(long id) {
        return entityManager.createQuery("from Media m where m.id = :id and m.deletedAt is null"
                        + " and m.visibility = :public", Media.class)
                .setParameter("id", id)
                .setParameter("public", MediaVisibility.PUBLIC)
                .getResultStream()
                .findFirst()
                .filter(media -> media.format.isImage())
                .flatMap(media -> storage.get(media.storageKey)
                        .map(data -> file(media, data, media.format, "original")));
    }

    /** A part of audio or video; empty if the object is missing. */
    public Optional<byte[]> part(File file, ByteRange.Part part) {
        return storage.getRange(file.storageKey(), part.from(), part.to());
    }

    /**
     * Permission to send a whole audio or video file, which keeps a thread busy as long as the
     * client reads. Players ask for parts, so only downloads need it.
     *
     * @throws MediaBusyException if too many are being sent
     */
    public Runnable acquireStream() {
        if (!streams.tryAcquire()) {
            throw new MediaBusyException();
        }
        AtomicBoolean released = new AtomicBoolean();
        return () -> {
            if (released.compareAndSet(false, true)) {
                streams.release();
            }
        };
    }

    public boolean exists(File file) {
        return storage.exists(file.storageKey());
    }

    public void copyTo(File file, OutputStream out) throws IOException {
        storage.copyTo(file.storageKey(), out);
    }

    private Optional<Media> find(Viewer viewer, UUID publicId) {
        Condition deliverable = rules.libraryVisible(viewer);
        return deliverable.bind(entityManager.createQuery("from Media m where m.publicId = :mId and "
                        + deliverable.hql(), Media.class))
                .setParameter("mId", publicId)
                .getResultStream()
                .findFirst();
    }

    private static File file(Media media, byte[] data, MediaFormat format, String variant) {
        return new File(data, data == null ? media.storageKey : null,
                data == null ? media.sizeBytes : data.length, format, media.visibility, media.sha256.substring(0, 16) + "-" + variant,
                media.format == MediaFormat.PDF ? media.originalFilename : null);
    }
}

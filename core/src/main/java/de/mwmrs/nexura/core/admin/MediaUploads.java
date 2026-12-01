package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.auth.Client;
import de.mwmrs.nexura.core.config.NexuraConfig;
import de.mwmrs.nexura.core.editing.InvalidInputException;
import de.mwmrs.nexura.core.editing.StaleVersionException;
import de.mwmrs.nexura.core.editing.Violation;
import de.mwmrs.nexura.core.media.FileSignature;
import de.mwmrs.nexura.core.media.Media;
import de.mwmrs.nexura.core.media.MediaBusyException;
import de.mwmrs.nexura.core.media.MediaFormat;
import de.mwmrs.nexura.core.media.MediaStorage;
import de.mwmrs.nexura.core.media.MediaVisibility;
import de.mwmrs.nexura.core.media.PendingUpload;
import de.mwmrs.nexura.core.media.UnusableFileException.Reason;
import de.mwmrs.nexura.core.media.UploadThrottle;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.jboss.logging.Logger;

/**
 * Uploads of large audio and video files in parts (SPEC §11): announced with their size, sent in
 * parts of {@link #PART_SIZE} bytes into an S3 multipart upload and completed into a medium.
 * Only whoever announced an upload may continue it; others get the same answer as for an unknown
 * one. The S3 upload is created only when the first part has an audio or video signature.
 *
 * <p>Completing, aborting and cleaning up exclude each other by a claim on the row and do their S3
 * work outside any transaction. The medium and {@code media_id} are written in one transaction, so
 * completing can be repeated after a lost answer or a crash.
 */
@ApplicationScoped
public class MediaUploads {

    /** S3 wants at least 5 MiB for all but the last part; must fit into the HTTP body limit. */
    public static final int PART_SIZE = 8 * 1024 * 1024;

    /** The most parts S3 accepts. */
    public static final int MAX_PARTS = 10_000;

    static final int MAX_OPEN = 3;
    static final int MAX_CLIENT_FILENAME = 1000;
    /** Own uploads idle for this long make room for a new one. */
    static final Duration ABANDONED = Duration.ofMinutes(15);
    /** A claim this old is left over from a crash. */
    static final Duration STALE_CLAIM = Duration.ofHours(1);
    private static final int HEAD = 64 * 1024;
    private static final long PART_WAIT_SECONDS = 10;
    private static final Logger LOG = Logger.getLogger(MediaUploads.class);

    private final EntityManager entityManager;
    private final MediaManager media;
    private final MediaStorage storage;
    private final UploadThrottle throttle;
    private final NexuraConfig.Media config;
    private final MediaVisibility defaultVisibility;
    private final Clock clock;
    private final Semaphore parts;

    MediaUploads(EntityManager entityManager, MediaManager media, MediaStorage storage, UploadThrottle throttle,
            NexuraConfig config, Clock clock) {
        this.entityManager = entityManager;
        this.media = media;
        this.storage = storage;
        this.throttle = throttle;
        this.config = config.media();
        this.defaultVisibility = MediaVisibility.byDefault(config);
        this.clock = clock;
        this.parts = new Semaphore(this.config.uploadParts());
    }

    /** Announces an upload; counts towards the upload limit like any other. */
    public UploadStarted start(Viewer viewer, Client client, UploadStart input) {
        MediaManager.requireUpload(viewer);
        if (!throttle.tryAcquire(viewer.userId())) {
            throw new UploadLimitException();
        }
        List<Violation> violations = new ArrayList<>();
        String filename = MediaManager.text(input.filename(), "filename", MAX_CLIENT_FILENAME, violations);
        String caption = MediaManager.text(input.caption(), "caption", MediaManager.MAX_CAPTION, violations);
        if (input.sizeBytes() == null || input.sizeBytes() <= 0) {
            violations.add(new Violation("file", "is required"));
        }
        Lists.throwIfAny(violations);
        if (input.sizeBytes() > config.maxAvSize()) {
            throw media.reject(viewer, client, Reason.TOO_LARGE, MediaManager.tooLarge(config.maxAvSize()));
        }
        makeRoom(viewer.userId());

        PendingUpload upload = new PendingUpload();
        upload.id = UUID.randomUUID();
        upload.userId = viewer.userId();
        upload.filename = MediaManager.cleanName(filename);
        upload.caption = caption;
        upload.visibility = input.visibility() == null ? defaultVisibility : input.visibility();
        upload.sizeBytes = input.sizeBytes();
        upload.createdAt = now();
        upload.updatedAt = upload.createdAt;
        inTransaction(() -> {
            // Two requests of one user at the same time must not both take the last place.
            entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(hashtextextended(?1, 0))")
                    .setParameter(1, "media-upload:" + viewer.userId())
                    .getSingleResult();
            if (open(viewer.userId()).size() >= MAX_OPEN) {
                throw new UploadLimitException();
            }
            entityManager.persist(upload);
            return null;
        });
        return new UploadStarted(upload.id, PART_SIZE);
    }

    /** Stores one part; sending it again replaces it. Reads the body only when there is memory for it. */
    public void putPart(Viewer viewer, Client client, UUID id, int number, InputStream body) {
        MediaManager.requireUpload(viewer);
        PendingUpload upload = load(viewer, id);
        if (upload.mediaId != null || upload.claim != null) {
            throw new StaleVersionException();
        }
        int count = partCount(upload.sizeBytes);
        if (number < 1 || number > count) {
            throw new InvalidInputException("part", "must be between 1 and " + count);
        }
        if (number > 1 && upload.s3UploadId == null) {
            throw new StaleVersionException();
        }
        acquirePart();
        try {
            byte[] data = read(body, partLength(upload.sizeBytes, number));
            if (number == 1) {
                upload = checkFirstPart(viewer, client, upload, data);
            }
            String etag = storage.putPart(upload.storageKey(), upload.s3UploadId, number, data)
                    .orElseThrow(() -> new UnknownRecordException("upload"));
            record(id, number, etag);
        } finally {
            parts.release();
        }
    }

    /**
     * Joins the parts and adds the medium to the library. Hashing reads the whole file from the
     * bucket. A repeated call answers with the same medium, or with "busy" while the first one runs.
     */
    public UploadResult complete(Viewer viewer, Client client, UUID id) {
        MediaManager.requireUpload(viewer);
        PendingUpload seen = load(viewer, id);
        if (seen.mediaId != null) {
            return new UploadResult(media.get(viewer, publicId(seen.mediaId)), false);
        }
        UUID claim = claim(id).orElseThrow(MediaBusyException::new);
        try {
            PendingUpload upload = load(viewer, id);
            Map<Integer, String> etags = etags(id);
            if (upload.s3UploadId == null || etags.size() != partCount(upload.sizeBytes)) {
                throw new InvalidInputException("file", "is incomplete");
            }
            String key = upload.storageKey();
            // Already joined by an earlier attempt that did not get to the end: the object is there.
            if (!storage.completeMultipart(key, upload.s3UploadId, etags) && !storage.exists(key)) {
                discard(upload, claim);
                throw new UnknownRecordException("upload");
            }
            Digest digest = new Digest();
            try {
                storage.copyTo(key, digest);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            if (digest.size != upload.sizeBytes
                    || FileSignature.detect(digest.head()).filter(upload.format::equals).isEmpty()) {
                discard(upload, claim);
                throw media.reject(viewer, client, Reason.DAMAGED);
            }
            UploadResult result = inTransaction(() -> finish(viewer, upload, claim, digest));
            if (!result.created()) {
                media.removeQuietly(key);
            }
            return result;
        } finally {
            release(id, claim);
        }
    }

    /** Discards an unfinished upload with its parts; a finished one is no longer there to abort. */
    public void abort(Viewer viewer, UUID id) {
        MediaManager.requireUpload(viewer);
        PendingUpload upload = load(viewer, id);
        if (upload.mediaId != null) {
            throw new UnknownRecordException("upload");
        }
        if (!claimAndDiscard(id)) {
            throw new MediaBusyException();
        }
    }

    /** Discards uploads without activity; called by the scheduler. Returns how many were removed. */
    public int purge() {
        OffsetDateTime before = now().minus(config.uploadExpiry());
        List<PendingUpload> expired = inTransaction(() -> entityManager
                .createQuery("from PendingUpload u where u.updatedAt < ?1 order by u.updatedAt", PendingUpload.class)
                .setParameter(1, before)
                .getResultList());
        int removed = 0;
        for (PendingUpload upload : expired) {
            try {
                if (upload.mediaId == null ? claimAndDiscard(upload.id) : forget(upload)) {
                    removed++;
                }
            } catch (RuntimeException e) {
                // The row stays, the next run tries again.
                LOG.warnf(e, "Could not discard the upload %s", upload.id);
            }
        }
        return removed;
    }

    // Internals

    private PendingUpload checkFirstPart(Viewer viewer, Client client, PendingUpload upload, byte[] data) {
        MediaFormat format = FileSignature.detect(data).filter(MediaFormat::isPlayable).orElse(null);
        if (format == null || (upload.format != null && upload.format != format)) {
            claimAndDiscard(upload.id);
            throw media.reject(viewer, client, Reason.UNSUPPORTED_TYPE, "must be an MP3, M4A, MP4 or WebM file");
        }
        if (upload.s3UploadId != null) {
            return upload;
        }
        String key = MediaStorage.originalKey(upload.id, format);
        String s3UploadId = storage.startMultipart(key, format);
        boolean first;
        try {
            first = inTransaction(() -> entityManager.createNativeQuery("UPDATE media_upload"
                            + " SET mime_type = ?1, s3_upload_id = ?2, updated_at = ?3"
                            + " WHERE id = ?4 AND s3_upload_id IS NULL AND claim IS NULL")
                    .setParameter(1, format.mimeType())
                    .setParameter(2, s3UploadId)
                    .setParameter(3, now())
                    .setParameter(4, upload.id)
                    .executeUpdate()) == 1;
        } catch (RuntimeException e) {
            storage.abortMultipart(key, s3UploadId);
            throw e;
        }
        if (!first) {
            storage.abortMultipart(key, s3UploadId);
            throw new MediaBusyException();
        }
        return load(viewer, upload.id);
    }

    private UploadResult finish(Viewer viewer, PendingUpload upload, UUID claim, Digest digest) {
        Media medium = new Media();
        medium.publicId = upload.id;
        medium.storageKey = upload.storageKey();
        medium.originalFilename = MediaManager.filename(upload.filename, upload.format);
        medium.format = upload.format;
        medium.sizeBytes = digest.size;
        medium.sha256 = digest.hex();
        medium.caption = upload.caption;
        medium.visibility = upload.visibility;
        medium.uploadedBy = viewer.userId();
        UploadResult result = media.insertOrFind(viewer, medium);
        int updated = entityManager.createNativeQuery("UPDATE media_upload"
                        + " SET media_id = (SELECT id FROM media WHERE public_id = ?1), updated_at = ?2"
                        + " WHERE id = ?3 AND claim = ?4")
                .setParameter(1, result.media().id())
                .setParameter(2, now())
                .setParameter(3, upload.id)
                .setParameter(4, claim)
                .executeUpdate();
        if (updated != 1) {
            // The claim was taken over, the object may be gone: undo the insert.
            throw new StaleVersionException();
        }
        return result;
    }

    private void makeRoom(long userId) {
        List<PendingUpload> open = inTransaction(() -> open(userId));
        if (open.size() < MAX_OPEN) {
            return;
        }
        OffsetDateTime idle = now().minus(ABANDONED);
        for (PendingUpload upload : open) {
            if (upload.updatedAt.isBefore(idle)) {
                claimAndDiscard(upload.id);
            }
        }
    }

    private List<PendingUpload> open(long userId) {
        return entityManager.createQuery("from PendingUpload u where u.userId = ?1 and u.mediaId is null",
                        PendingUpload.class)
                .setParameter(1, userId)
                .getResultList();
    }

    /** Someone else's uploads answer like unknown ones. */
    private PendingUpload load(Viewer viewer, UUID id) {
        return inTransaction(() -> entityManager.createQuery("from PendingUpload u where u.id = ?1 and u.userId = ?2",
                        PendingUpload.class)
                .setParameter(1, id)
                .setParameter(2, viewer.userId())
                .getResultStream()
                .findFirst())
                .orElseThrow(() -> new UnknownRecordException("upload"));
    }

    private UUID publicId(long mediaId) {
        return inTransaction(() -> entityManager.find(Media.class, mediaId)).publicId;
    }

    private Map<Integer, String> etags(UUID id) {
        return inTransaction(() -> {
            @SuppressWarnings("unchecked")
            List<Object[]> rows = entityManager.createNativeQuery(
                            "SELECT part_number, etag FROM media_upload_part WHERE upload_id = ?1")
                    .setParameter(1, id)
                    .getResultList();
            Map<Integer, String> etags = new TreeMap<>();
            rows.forEach(row -> etags.put(((Number) row[0]).intValue(), (String) row[1]));
            return etags;
        });
    }

    private void record(UUID id, int number, String etag) {
        inTransaction(() -> {
            // Locks the row: either the part is recorded before a claim, or it is refused.
            int updated = entityManager.createNativeQuery("UPDATE media_upload SET updated_at = ?1"
                            + " WHERE id = ?2 AND claim IS NULL AND media_id IS NULL")
                    .setParameter(1, now())
                    .setParameter(2, id)
                    .executeUpdate();
            if (updated == 0) {
                throw new StaleVersionException();
            }
            return entityManager.createNativeQuery("INSERT INTO media_upload_part (upload_id, part_number, etag)"
                            + " VALUES (?1, ?2, ?3) ON CONFLICT (upload_id, part_number) DO UPDATE SET etag = ?3")
                    .setParameter(1, id)
                    .setParameter(2, number)
                    .setParameter(3, etag)
                    .executeUpdate();
        });
    }

    private Optional<UUID> claim(UUID id) {
        UUID claim = UUID.randomUUID();
        int updated = inTransaction(() -> entityManager.createNativeQuery("UPDATE media_upload"
                        + " SET claim = ?1, claimed_at = ?2"
                        + " WHERE id = ?3 AND media_id IS NULL AND (claim IS NULL OR claimed_at < ?4)")
                .setParameter(1, claim)
                .setParameter(2, now())
                .setParameter(3, id)
                .setParameter(4, now().minus(STALE_CLAIM))
                .executeUpdate());
        return updated == 1 ? Optional.of(claim) : Optional.empty();
    }

    private void release(UUID id, UUID claim) {
        inTransaction(() -> entityManager.createNativeQuery("UPDATE media_upload SET claim = NULL, claimed_at = NULL"
                        + " WHERE id = ?1 AND claim = ?2")
                .setParameter(1, id)
                .setParameter(2, claim)
                .executeUpdate());
    }

    /** False if the upload is being completed or discarded elsewhere, or finished. */
    private boolean claimAndDiscard(UUID id) {
        Optional<UUID> claim = claim(id);
        if (claim.isEmpty()) {
            return false;
        }
        try {
            // Read again: the first part may have created the S3 upload in the meantime.
            discard(inTransaction(() -> entityManager.find(PendingUpload.class, id)), claim.get());
            return true;
        } finally {
            release(id, claim.get());
        }
    }

    /** Removes parts, object and row of a claimed upload. */
    private void discard(PendingUpload upload, UUID claim) {
        if (upload.s3UploadId != null) {
            storage.abortMultipart(upload.storageKey(), upload.s3UploadId);
            // Joined, but never became a medium.
            storage.delete(upload.storageKey());
        }
        inTransaction(() -> entityManager.createNativeQuery("DELETE FROM media_upload"
                        + " WHERE id = ?1 AND claim = ?2 AND media_id IS NULL")
                .setParameter(1, upload.id)
                .setParameter(2, claim)
                .executeUpdate());
    }

    /** Removes the row of a finished upload, and its object if it was a duplicate. */
    private boolean forget(PendingUpload upload) {
        if (!publicId(upload.mediaId).equals(upload.id)) {
            storage.delete(upload.storageKey());
        }
        return inTransaction(() -> entityManager.createNativeQuery("DELETE FROM media_upload WHERE id = ?1")
                .setParameter(1, upload.id)
                .executeUpdate()) == 1;
    }

    private void acquirePart() {
        try {
            if (!parts.tryAcquire(PART_WAIT_SECONDS, TimeUnit.SECONDS)) {
                throw new MediaBusyException();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MediaBusyException();
        }
    }

    private static byte[] read(InputStream body, int length) {
        try {
            byte[] data = body == null ? new byte[0] : body.readNBytes(length);
            if (data.length != length || body.read() != -1) {
                throw new InvalidInputException("part", "must have " + length + " bytes");
            }
            return data;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static int partCount(long size) {
        return Math.toIntExact((size + PART_SIZE - 1) / PART_SIZE);
    }

    static int partLength(long size, int number) {
        return (int) Math.min(PART_SIZE, size - (number - 1L) * PART_SIZE);
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(clock);
    }

    private static <T> T inTransaction(Supplier<T> work) {
        return QuarkusTransaction.requiringNew().call(work::get);
    }

    /** Hashes and counts what is written to it and keeps the beginning. */
    private static final class Digest extends OutputStream {

        private final MessageDigest sha256;
        private final byte[] head = new byte[HEAD];
        private long size;

        Digest() {
            try {
                sha256 = MessageDigest.getInstance("SHA-256");
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
        }

        @Override
        public void write(int b) {
            write(new byte[] {(byte) b}, 0, 1);
        }

        @Override
        public void write(byte[] data, int offset, int length) {
            sha256.update(data, offset, length);
            if (size < HEAD) {
                System.arraycopy(data, offset, head, (int) size, (int) Math.min(length, HEAD - size));
            }
            size += length;
        }

        byte[] head() {
            return Arrays.copyOf(head, (int) Math.min(size, HEAD));
        }

        String hex() {
            return HexFormat.of().formatHex(sha256.digest());
        }
    }
}

package de.mwmrs.nexura.core.importing;

import de.mwmrs.nexura.core.cache.SiteChanged;
import de.mwmrs.nexura.core.media.Media;
import de.mwmrs.nexura.core.media.MediaImages;
import de.mwmrs.nexura.core.media.MediaIngest;
import de.mwmrs.nexura.core.media.MediaStorage;
import de.mwmrs.nexura.core.media.MediaVisibility;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.jboss.logging.Logger;

/**
 * Imported media (SPEC §16.2, step 3). Files are checked and re-encoded by {@link MediaIngest}
 * outside any transaction; the object goes to the bucket first and is removed again if the row
 * cannot be written (as for uploads). Every medium has its own transaction, or joins the dry
 * run's, in which case nothing is written to the bucket.
 *
 * <p>A file with the same bytes as an existing medium is linked to it, but only to a public one
 * or one from this import: an import must never expose someone else's protected medium. A second
 * run updates alt text and caption of media that are untouched since the import (same version).
 */
@ApplicationScoped
public class ImportedMedia {

    public static final String TYPE = "attachment";
    private static final Logger LOG = Logger.getLogger(ImportedMedia.class);
    static final int MAX_ALT = 1000;
    static final int MAX_CAPTION = 2000;
    static final int MAX_FILENAME = 255;

    /**
     * A file from the source.
     *
     * @param sha256 hex SHA-256 of the source bytes ({@link MediaIngest#sha256})
     */
    public record ImportedFile(String sourceId, String filename, String sha256, String alt, String caption,
            Long uploadedBy, OffsetDateTime createdAt) {
    }

    private final EntityManager entityManager;
    private final ImportMappings mappings;
    private final MediaStorage storage;
    private final Event<SiteChanged> siteChanged;

    ImportedMedia(EntityManager entityManager, ImportMappings mappings, MediaStorage storage,
            Event<SiteChanged> siteChanged) {
        this.entityManager = entityManager;
        this.mappings = mappings;
        this.storage = storage;
        this.siteChanged = siteChanged;
    }

    /**
     * The result for a file that needs no (new) processing: imported before with the same bytes,
     * or identical to a medium it may be linked to. Empty if the file must be prepared and stored.
     */
    public Optional<Result> reuse(String system, ImportedFile file) {
        return QuarkusTransaction.joiningExisting().call(() -> {
            List<String> notes = new ArrayList<>();
            Optional<Mapping> mapping = mappings.find(system, TYPE, file.sourceId());
            Media mapped = mapping.map(m -> entityManager.find(Media.class, m.targetId())).orElse(null);
            if (mapped != null && mapped.deletedAt != null) {
                notes.add("in Nexura gelöscht, nicht erneut importiert");
                return Optional.of(Result.of(Outcome.KEPT, mapped.id, notes));
            }
            if (mapped != null && mapping.get().linked()) {
                return Optional.of(Result.of(Outcome.LINKED, mapped.id, notes));
            }
            if (mapped != null && mapped.sha256.equals(file.sha256())) {
                return Optional.of(update(system, file, mapped, mapping.get(), notes));
            }
            if (mapped == null) {
                Optional<Media> same = linkable(system, file.sha256());
                if (same.isPresent()) {
                    boolean ours = mappings.isTarget(system, TYPE, same.get().id);
                    mappings.put(system, TYPE, file.sourceId(), same.get().id, !ours, ours ? same.get().version : null);
                    notes.add("gleiche Datei wie das vorhandene Medium „" + same.get().originalFilename + "“");
                    return Optional.of(Result.of(Outcome.LINKED, same.get().id, notes));
                }
            }
            return Optional.empty();
        });
    }

    /**
     * Stores a prepared file as a new medium, or replaces the file of a medium that was imported
     * before from other bytes. In a dry run nothing goes to the bucket.
     */
    public Result store(String system, ImportedFile file, MediaIngest.Prepared prepared, boolean dryRun) {
        List<String> notes = new ArrayList<>();
        UUID publicId = UUID.randomUUID();
        String key = MediaStorage.originalKey(publicId, prepared.format());
        if (!dryRun) {
            storage.put(key, prepared.data(), prepared.format());
        }
        try {
            return QuarkusTransaction.joiningExisting().call(() -> {
                Optional<Mapping> mapping = mappings.find(system, TYPE, file.sourceId());
                Media old = mapping.map(m -> entityManager.find(Media.class, m.targetId())).orElse(null);
                Media media = new Media();
                media.publicId = publicId;
                media.storageKey = key;
                media.originalFilename = filename(file.filename());
                media.format = prepared.format();
                media.sizeBytes = prepared.data().length;
                media.sha256 = file.sha256();
                media.width = prepared.width();
                media.height = prepared.height();
                media.altText = text(file.alt(), MAX_ALT, "Alt-Text", notes);
                media.caption = text(file.caption(), MAX_CAPTION, "Beschriftung", notes);
                media.visibility = MediaVisibility.PUBLIC;
                media.uploadedBy = file.uploadedBy();
                entityManager.persist(media);
                entityManager.flush();
                if (file.createdAt() != null) {
                    entityManager.createNativeQuery("UPDATE media SET created_at = ?1 WHERE id = ?2")
                            .setParameter(1, file.createdAt()).setParameter(2, media.id).executeUpdate();
                }
                if (old != null) {
                    notes.add("Datei in WordPress geändert, als neues Medium importiert; das bisherige bleibt");
                }
                mappings.put(system, TYPE, file.sourceId(), media.id, false, media.version);
                siteChanged.fire(new SiteChanged("medium imported"));
                return Result.of(Outcome.CREATED, media.id, notes);
            });
        } catch (RuntimeException e) {
            if (!dryRun) {
                removeQuietly(key);
            }
            throw e;
        }
    }

    /**
     * Sets the visibility of untouched imported media after the content step: protected if the
     * medium is used (image, gallery, featured image: {@code content_media}) only by restricted
     * content, otherwise public. Media that are only linked stay public, because protected
     * delivery checks {@code content_media}. Returns the number of changed media.
     */
    public int adjustVisibility(String system) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager.createNativeQuery("""
                SELECT m.id, count(c.id) > 0 AND bool_and(c.visibility = 'restricted')
                FROM import_mapping im
                JOIN media m ON m.id = im.target_id
                LEFT JOIN content_media cm ON cm.media_id = m.id
                LEFT JOIN content c ON c.id = cm.content_id
                WHERE im.source_system = ?1 AND im.source_type = ?2 AND NOT im.linked
                  AND m.version = im.target_version AND m.deleted_at IS NULL
                GROUP BY m.id""")
                .setParameter(1, system).setParameter(2, TYPE)
                .getResultList();
        int changed = 0;
        for (Object[] row : rows) {
            Media media = entityManager.find(Media.class, ((Number) row[0]).longValue());
            MediaVisibility wanted = Boolean.TRUE.equals(row[1]) ? MediaVisibility.PROTECTED : MediaVisibility.PUBLIC;
            if (media.visibility != wanted) {
                media.visibility = wanted;
                entityManager.flush();
                updateVersions(system, media);
                changed++;
            }
        }
        if (changed > 0) {
            siteChanged.fire(new SiteChanged("imported media visibility"));
        }
        return changed;
    }

    /**
     * What imported content needs to know about a medium.
     *
     * @param path  where its file is delivered ({@link MediaImages#originalUrl})
     * @param image true for images (usable in image and gallery blocks)
     */
    public record Ref(UUID publicId, String path, boolean image) {
    }

    public Optional<Ref> ref(long mediaId) {
        return Optional.ofNullable(entityManager.find(Media.class, mediaId))
                .filter(m -> m.deletedAt == null)
                .map(m -> new Ref(m.publicId, MediaImages.originalUrl(m), m.format.isImage()));
    }

    private Result update(String system, ImportedFile file, Media media, Mapping mapping, List<String> notes) {
        if (!Objects.equals(mapping.targetVersion(), media.version)) {
            return Result.of(Outcome.KEPT, media.id, notes);
        }
        String alt = text(file.alt(), MAX_ALT, "Alt-Text", notes);
        String caption = text(file.caption(), MAX_CAPTION, "Beschriftung", notes);
        if (Objects.equals(alt, media.altText) && Objects.equals(caption, media.caption)) {
            return Result.of(Outcome.UNCHANGED, media.id, notes);
        }
        media.altText = alt;
        media.caption = caption;
        entityManager.flush();
        mappings.put(system, TYPE, file.sourceId(), media.id, false, media.version);
        siteChanged.fire(new SiteChanged("medium import updated"));
        return Result.of(Outcome.UPDATED, media.id, notes);
    }

    /** Keeps "untouched" true for every mapping of this medium after the importer changed it. */
    private void updateVersions(String system, Media media) {
        entityManager.createNativeQuery("UPDATE import_mapping SET target_version = ?1"
                        + " WHERE source_system = ?2 AND source_type = ?3 AND target_id = ?4 AND NOT linked")
                .setParameter(1, media.version).setParameter(2, system).setParameter(3, TYPE)
                .setParameter(4, media.id).executeUpdate();
    }

    private Optional<Media> linkable(String system, String sha256) {
        return entityManager.createQuery("from Media m where m.sha256 = ?1 and m.deletedAt is null order by m.id",
                        Media.class)
                .setParameter(1, sha256).getResultStream()
                .filter(m -> m.visibility == MediaVisibility.PUBLIC || mappings.isTarget(system, TYPE, m.id))
                .findFirst();
    }

    private void removeQuietly(String key) {
        try {
            storage.delete(key);
        } catch (RuntimeException e) {
            LOG.warnf("Could not remove %s after a failed import", key);
        }
    }

    private static String filename(String name) {
        String n = name == null || name.isBlank() ? "datei" : name.strip().replaceAll("[\\p{Cntrl}/\\\\]", "_");
        return n.length() > MAX_FILENAME ? n.substring(n.length() - MAX_FILENAME) : n;
    }

    private static String text(String value, int max, String label, List<String> notes) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String text = value.strip();
        if (text.length() > max) {
            notes.add(label + " auf " + max + " Zeichen gekürzt");
            text = text.substring(0, max).strip();
        }
        return text;
    }
}

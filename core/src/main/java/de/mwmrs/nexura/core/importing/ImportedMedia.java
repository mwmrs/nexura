package de.mwmrs.nexura.core.importing;

import de.mwmrs.nexura.core.cache.SiteChanged;
import de.mwmrs.nexura.core.media.Media;
import de.mwmrs.nexura.core.media.MediaImages;
import de.mwmrs.nexura.core.media.MediaIngest;
import de.mwmrs.nexura.core.media.MediaKind;
import de.mwmrs.nexura.core.media.MediaStorage;
import de.mwmrs.nexura.core.media.MediaVisibility;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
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
 * run updates alt text and caption of media that are untouched since the import (same version as
 * the last one the importer wrote). If several attachments have the same file, the one with the
 * lowest source ID keeps the texts up to date; the others count as linked.
 * New media are protected until {@link #adjustVisibility} finds public content that uses them.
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
     * @param sourceId the attachment ID, or {@link ImportMappings#pathId} of a file outside the media library
     * @param sha256   hex SHA-256 of the source bytes ({@link MediaIngest#sha256})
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
                return Optional.of(update(system, file, mapped, notes));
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
            storage.put(key, prepared);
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
                media.sizeBytes = prepared.size();
                media.sha256 = file.sha256();
                media.width = prepared.width();
                media.height = prepared.height();
                media.altText = text(file.alt(), MAX_ALT, "Alt-Text", notes);
                media.caption = text(file.caption(), MAX_CAPTION, "Beschriftung", notes);
                media.visibility = MediaVisibility.PROTECTED; // until adjustVisibility finds public use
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
     * Visibility of this import's own media (not those linked to existing media).
     *
     * @param published  how many became public
     * @param restricted how many became protected although they were public before
     * @param unused     file names of protected media that no content refers to
     */
    public record VisibilityReport(int published, int restricted, long publicMedia, long protectedMedia,
            List<String> unused) {
    }

    /**
     * Sets the visibility of untouched imported media after the content step: public only if a live
     * content item that guests may read (after inheritance) refers to the medium, otherwise
     * protected. Protected media are still delivered to everyone who may read content that refers
     * to them.
     */
    public VisibilityReport adjustVisibility(String system) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager.createNativeQuery("""
                SELECT m.id,
                       EXISTS (SELECT 1 FROM content_media cm
                               JOIN content c ON c.id = cm.content_id
                               JOIN content_access_source s ON s.content_id = c.id
                               JOIN content src ON src.id = s.source_id
                               WHERE cm.media_id = m.id AND src.visibility = 'public'
                                 AND c.status = 'published' AND c.published_at <= now()),
                       EXISTS (SELECT 1 FROM content_media cm WHERE cm.media_id = m.id),
                       m.version = (SELECT max(im.target_version) FROM import_mapping im
                                    WHERE im.source_system = ?1 AND im.source_type = ?2 AND im.target_id = m.id
                                      AND NOT im.linked)
                FROM media m
                WHERE m.deleted_at IS NULL
                  AND EXISTS (SELECT 1 FROM import_mapping im
                              WHERE im.source_system = ?1 AND im.source_type = ?2 AND im.target_id = m.id
                                AND NOT im.linked)
                ORDER BY m.id""")
                .setParameter(1, system).setParameter(2, TYPE)
                .getResultList();
        int published = 0;
        int restricted = 0;
        Set<Long> publicMedia = new HashSet<>();
        Set<Long> protectedMedia = new HashSet<>();
        List<String> unused = new ArrayList<>();
        for (Object[] row : rows) {
            Media media = entityManager.find(Media.class, ((Number) row[0]).longValue());
            MediaVisibility wanted = Boolean.TRUE.equals(row[1]) ? MediaVisibility.PUBLIC : MediaVisibility.PROTECTED;
            if (Boolean.TRUE.equals(row[3]) && media.visibility != wanted) {
                media.visibility = wanted;
                entityManager.flush();
                updateVersions(system, media);
                if (wanted == MediaVisibility.PUBLIC) {
                    published++;
                } else {
                    restricted++;
                }
            }
            if (media.visibility == MediaVisibility.PUBLIC) {
                publicMedia.add(media.id);
            } else if (protectedMedia.add(media.id) && !Boolean.TRUE.equals(row[2])) {
                unused.add(media.originalFilename);
            }
        }
        if (published + restricted > 0) {
            siteChanged.fire(new SiteChanged("imported media visibility"));
        }
        return new VisibilityReport(published, restricted, publicMedia.size(), protectedMedia.size(), unused);
    }

    /**
     * What imported content needs to know about a medium.
     *
     * @param path where its file is delivered ({@link MediaImages#originalUrl})
     * @param kind decides in which blocks it can be used
     */
    public record Ref(UUID publicId, String path, MediaKind kind) {

        public boolean image() {
            return kind == MediaKind.IMAGE;
        }
    }

    public Optional<Ref> ref(long mediaId) {
        return Optional.ofNullable(entityManager.find(Media.class, mediaId))
                .filter(m -> m.deletedAt == null)
                .map(m -> new Ref(m.publicId, MediaImages.originalUrl(m), m.format.kind()));
    }

    private Result update(String system, ImportedFile file, Media media, List<String> notes) {
        if (!Objects.equals(importedVersion(system, media.id), media.version)) {
            return Result.of(Outcome.KEPT, media.id, notes);
        }
        if (!file.sourceId().equals(primarySource(system, media.id))) {
            return Result.of(Outcome.LINKED, media.id, notes);
        }
        String alt = text(file.alt(), MAX_ALT, "Alt-Text", notes);
        String caption = text(file.caption(), MAX_CAPTION, "Beschriftung", notes);
        if (Objects.equals(alt, media.altText) && Objects.equals(caption, media.caption)) {
            return Result.of(Outcome.UNCHANGED, media.id, notes);
        }
        media.altText = alt;
        media.caption = caption;
        entityManager.flush();
        updateVersions(system, media);
        siteChanged.fire(new SiteChanged("medium import updated"));
        return Result.of(Outcome.UPDATED, media.id, notes);
    }

    /**
     * The version of the medium after the importer last wrote it: the highest of its own mappings,
     * because importers before #96 recorded it only in the mapping that wrote.
     */
    private Long importedVersion(String system, long mediaId) {
        return ((Number) Objects.requireNonNullElse(entityManager.createNativeQuery("SELECT max(target_version)"
                        + " FROM import_mapping WHERE source_system = ?1 AND source_type = ?2 AND target_id = ?3"
                        + " AND NOT linked")
                .setParameter(1, system).setParameter(2, TYPE).setParameter(3, mediaId)
                .getSingleResult(), -1L)).longValue();
    }

    /** The attachment whose texts a medium shows: the lowest of its own source IDs (numerically for WordPress IDs). */
    private String primarySource(String system, long mediaId) {
        return (String) entityManager.createNativeQuery("SELECT source_id FROM import_mapping"
                        + " WHERE source_system = ?1 AND source_type = ?2 AND target_id = ?3 AND NOT linked"
                        + " ORDER BY length(source_id), source_id LIMIT 1")
                .setParameter(1, system).setParameter(2, TYPE).setParameter(3, mediaId)
                .getSingleResult();
    }

    /** Keeps "untouched" true for every own mapping of this medium after the importer changed it. */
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

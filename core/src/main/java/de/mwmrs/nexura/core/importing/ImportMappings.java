package de.mwmrs.nexura.core.importing;

import de.mwmrs.nexura.core.media.MediaIngest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Optional;

/**
 * The table {@code import_mapping} (SPEC §16.4). Callers check that the target still exists: a
 * mapping whose target was deleted in Nexura counts as missing and is replaced by {@link #put}.
 */
@ApplicationScoped
public class ImportMappings {

    /** Limit of {@code import_mapping.source_id}. */
    static final int MAX_SOURCE_ID = 200;

    private final EntityManager entityManager;
    private final Clock clock;

    ImportMappings(EntityManager entityManager, Clock clock) {
        this.entityManager = entityManager;
        this.clock = clock;
    }

    /** The source ID of a record that is identified by its path; long paths are shortened to a hash. */
    public static String pathId(String path) {
        return path.length() <= MAX_SOURCE_ID ? path
                : "sha256:" + MediaIngest.sha256(path.getBytes(StandardCharsets.UTF_8));
    }

    public Optional<Mapping> find(String system, String type, String sourceId) {
        ImportMapping mapping = entityManager.find(ImportMapping.class, new ImportMapping.Key(system, type, sourceId));
        return Optional.ofNullable(mapping).map(m -> new Mapping(m.targetId, m.linked, m.targetVersion));
    }

    /** True if some record of this source system and type was imported into {@code targetId}. */
    public boolean isTarget(String system, String type, long targetId) {
        return !entityManager.createQuery("select 1 from ImportMapping m where m.key.system = ?1"
                        + " and m.key.type = ?2 and m.targetId = ?3", Integer.class)
                .setParameter(1, system).setParameter(2, type).setParameter(3, targetId)
                .setMaxResults(1).getResultList().isEmpty();
    }

    /** Creates or replaces the mapping of one record. */
    public void put(String system, String type, String sourceId, long targetId, boolean linked) {
        put(system, type, sourceId, targetId, linked, null);
    }

    /** Creates or replaces the mapping of one record, with the target's version after the import. */
    public void put(String system, String type, String sourceId, long targetId, boolean linked, Long targetVersion) {
        ImportMapping.Key key = new ImportMapping.Key(system, type, sourceId);
        ImportMapping mapping = entityManager.find(ImportMapping.class, key);
        boolean created = mapping == null;
        if (created) {
            mapping = new ImportMapping();
            mapping.key = key;
        }
        mapping.targetId = targetId;
        mapping.linked = linked;
        mapping.targetVersion = targetVersion;
        mapping.importedAt = OffsetDateTime.now(clock);
        if (created) {
            entityManager.persist(mapping);
        }
    }
}

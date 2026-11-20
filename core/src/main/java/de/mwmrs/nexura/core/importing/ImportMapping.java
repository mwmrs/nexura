package de.mwmrs.nexura.core.importing;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.OffsetDateTime;

/** One imported record and its Nexura counterpart (SPEC §5.3). */
@Entity
@Table(name = "import_mapping")
class ImportMapping {

    @EmbeddedId
    Key key;

    @Column(name = "target_id")
    long targetId;

    /** The target existed before the import; the importer never changes it. */
    boolean linked;

    /** Version of the target after the import, where untouched means "still this version". */
    @Column(name = "target_version")
    Long targetVersion;

    @Column(name = "imported_at")
    OffsetDateTime importedAt;

    @Embeddable
    record Key(
            @Column(name = "source_system") String system,
            @Column(name = "source_type") String type,
            @Column(name = "source_id") String sourceId) implements Serializable {
    }
}

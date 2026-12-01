package de.mwmrs.nexura.core.redirect;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.OffsetDateTime;

/** A redirect from an old path (SPEC §5.3), checked before routing (SPEC §8.1). */
@Entity
@Table(name = "redirect")
public class Redirect extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "source_path")
    public String sourcePath;

    /** A fixed target; null for 410 Gone and for redirects to content. */
    @Column(name = "target_path")
    public String targetPath;

    /** The content it leads to, wherever that is now and only for its readers; null for a fixed target. */
    @Column(name = "content_id")
    public Long contentId;

    @Column(name = "status_code")
    public int statusCode;

    /** Counted by {@code RedirectService} in the database; never written back from the entity. */
    @Column(updatable = false)
    public long hits;

    @Column(name = "created_at", insertable = false, updatable = false)
    public OffsetDateTime createdAt;

    @Version
    public long version;
}

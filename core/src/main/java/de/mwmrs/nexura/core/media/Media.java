package de.mwmrs.nexura.core.media;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.UpdateTimestamp;

/**
 * An uploaded image, audio, video or PDF file (SPEC §5.2, §11). The file lives in the private bucket under
 * {@link #storageKey}; outside the app a medium is only known by its {@link #publicId}.
 */
@Entity
@Table(name = "media")
public class Media extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "public_id")
    public UUID publicId;

    @Column(name = "storage_key")
    public String storageKey;

    @Column(name = "original_filename")
    public String originalFilename;

    @Convert(converter = MediaFormat.Converter.class)
    @Column(name = "mime_type")
    public MediaFormat format;

    @Column(name = "size_bytes")
    public long sizeBytes;

    /** SHA-256 of the uploaded bytes (hex), before re-encoding: finds repeated uploads. */
    public String sha256;

    /** Images only. */
    public Integer width;

    public Integer height;

    @Column(name = "alt_text")
    public String altText;

    public String caption;

    /** An admin or editor allowed sending this image to the AI provider (#101). */
    @Column(name = "ai_allowed")
    public boolean aiAllowed;

    /** {@link #altText} is an AI suggestion that nobody has changed since (#101). */
    @Column(name = "alt_ai")
    public boolean altAi;

    @Convert(converter = MediaVisibility.Converter.class)
    public MediaVisibility visibility = MediaVisibility.PROTECTED;

    /** Null once the uploader's account is deleted. */
    @Column(name = "uploaded_by")
    public Long uploadedBy;

    @Version
    public long version;

    @Column(name = "created_at", insertable = false, updatable = false)
    public OffsetDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    public OffsetDateTime updatedAt;

    @Column(name = "deleted_at")
    public OffsetDateTime deletedAt;
}

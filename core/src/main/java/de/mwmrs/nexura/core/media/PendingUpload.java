package de.mwmrs.nexura.core.media;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * An upload of a large audio or video file in parts (SPEC §11). Written only by
 * {@code core.admin.MediaUploads}, after the insert with conditional SQL updates; the ETags of its
 * parts are in {@code media_upload_part}.
 */
@Entity
@Table(name = "media_upload")
public class PendingUpload extends PanacheEntityBase {

    /** Becomes the public ID of the medium. */
    @Id
    public UUID id;

    /** Null once the uploader's account is deleted; the cleanup removes the upload then. */
    @Column(name = "user_id")
    public Long userId;

    public String filename;

    public String caption;

    @Convert(converter = MediaVisibility.Converter.class)
    public MediaVisibility visibility;

    /** Size of the whole file as announced; the parts must add up to it. */
    @Column(name = "size_bytes")
    public long sizeBytes;

    /** Null until the first part passed the signature check, like {@link #s3UploadId}. */
    @Convert(converter = MediaFormat.Converter.class)
    @Column(name = "mime_type")
    public MediaFormat format;

    @Column(name = "s3_upload_id")
    public String s3UploadId;

    /** Held while the upload is completed or discarded. */
    public UUID claim;

    @Column(name = "claimed_at")
    public OffsetDateTime claimedAt;

    /** The medium it became. */
    @Column(name = "media_id")
    public Long mediaId;

    @Column(name = "created_at")
    public OffsetDateTime createdAt;

    /** Last activity. */
    @Column(name = "updated_at")
    public OffsetDateTime updatedAt;

    /** Only with a {@link #format}. */
    public String storageKey() {
        return MediaStorage.originalKey(id, format);
    }
}

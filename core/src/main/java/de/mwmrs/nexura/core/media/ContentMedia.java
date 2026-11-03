package de.mwmrs.nexura.core.media;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;

/**
 * A medium that a content item refers to (image, gallery, featured image), derived on save
 * (SPEC §5.2). Grants access to protected media and blocks their deletion.
 */
@Entity
@Table(name = "content_media")
@IdClass(ContentMedia.Key.class)
public class ContentMedia extends PanacheEntityBase {

    public record Key(Long contentId, Long mediaId) implements Serializable {
    }

    @Id
    @Column(name = "content_id")
    public Long contentId;

    @Id
    @Column(name = "media_id")
    public Long mediaId;

    public static ContentMedia of(long contentId, long mediaId) {
        ContentMedia reference = new ContentMedia();
        reference.contentId = contentId;
        reference.mediaId = mediaId;
        return reference;
    }
}

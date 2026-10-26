package de.mwmrs.nexura.core.content;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

/**
 * Read-only mapping of the view {@code content_access_source}: the item whose visibility and ACL
 * apply to a content item, after resolving page inheritance (SPEC §6.2). Only used in queries.
 */
@Entity
@Immutable
@Table(name = "content_access_source")
public class ContentAccessSource {

    @Id
    @Column(name = "content_id")
    public Long contentId;

    @Column(name = "source_id")
    public Long sourceId;
}

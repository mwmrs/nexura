package de.mwmrs.nexura.core.content;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

/**
 * Read-only mapping of {@code content_search}, the full-text vector of a content item. A database
 * trigger writes it; the application only joins it in search queries ({@link ContentSearch}).
 */
@Entity
@Immutable
@Table(name = "content_search")
public class ContentSearchEntry {

    @Id
    @Column(name = "content_id")
    public Long contentId;

    /**
     * The {@code tsvector}; never read, only passed to the search functions in queries. The column
     * definition keeps Hibernate's schema validation (dev mode) from expecting a {@code varchar}.
     */
    @Column(insertable = false, updatable = false, columnDefinition = "tsvector")
    public String vector;
}

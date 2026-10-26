package de.mwmrs.nexura.core.term;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;

/** Assignment of a term to a content item. */
@Entity
@Table(name = "content_term")
@IdClass(ContentTerm.Key.class)
public class ContentTerm extends PanacheEntityBase {

    public record Key(Long contentId, Long termId) implements Serializable {
    }

    @Id
    @Column(name = "content_id")
    public Long contentId;

    @Id
    @Column(name = "term_id")
    public Long termId;

    public static ContentTerm of(long contentId, long termId) {
        ContentTerm assignment = new ContentTerm();
        assignment.contentId = contentId;
        assignment.termId = termId;
        return assignment;
    }
}

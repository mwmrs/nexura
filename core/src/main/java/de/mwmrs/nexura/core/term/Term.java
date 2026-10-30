package de.mwmrs.nexura.core.term;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** A category or tag (SPEC §5.2). */
@Entity
@Table(name = "term")
public class Term extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Convert(converter = Taxonomy.Converter.class)
    public Taxonomy taxonomy;

    public String name;

    public String slug;

    public String description;

    @Column(name = "parent_id")
    public Long parentId;

    @Version
    public long version;
}

package de.mwmrs.nexura.core.menu;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A navigation menu, assigned to a menu location declared by the theme (SPEC §5.2). */
@Entity
@Table(name = "menu")
public class Menu extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    public String name;

    public String location;

    /**
     * Optimistic locking for the admin. Raised by {@code MenuManager} itself (no {@code @Version}),
     * because a change of the items alone does not touch this row.
     */
    public long version;
}

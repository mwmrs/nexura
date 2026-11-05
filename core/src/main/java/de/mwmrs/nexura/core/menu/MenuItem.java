package de.mwmrs.nexura.core.menu;

import com.fasterxml.jackson.annotation.JsonValue;
import de.mwmrs.nexura.core.persistence.LowercaseEnumConverter;
import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Locale;

@Entity
@Table(name = "menu_item")
public class MenuItem extends PanacheEntityBase {

    public enum TargetType {
        CONTENT,
        TERM,
        URL;

        /** Lower-case name, as stored in the database and used in the API. */
        @JsonValue
        public String code() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static class Converter extends LowercaseEnumConverter<TargetType> {
            public Converter() {
                super(TargetType.class);
            }
        }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "menu_id")
    public Long menuId;

    @Column(name = "parent_id")
    public Long parentId;

    public int position;

    public String label;

    @Column(name = "target_type")
    @Convert(converter = TargetType.Converter.class)
    public TargetType targetType;

    @Column(name = "target_id")
    public Long targetId;

    public String url;

    @Column(name = "open_in_new_tab")
    public boolean openInNewTab;
}

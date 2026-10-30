package de.mwmrs.nexura.core.content;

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

/** Rights of a user or group on one content item (SPEC §5.2, §6.2), as one level. */
@Entity
@Table(name = "content_acl")
public class ContentAcl extends PanacheEntityBase {

    public enum PrincipalType {
        USER,
        GROUP;

        /** Lower-case name, as stored in the database and used in the API. */
        @JsonValue
        public String code() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static class Converter extends LowercaseEnumConverter<PrincipalType> {
            public Converter() {
                super(PrincipalType.class);
            }
        }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "content_id")
    public Long contentId;

    @Column(name = "principal_type")
    @Convert(converter = PrincipalType.Converter.class)
    public PrincipalType principalType;

    @Column(name = "principal_id")
    public Long principalId;

    @Convert(converter = AclPermission.Converter.class)
    public AclPermission permission = AclPermission.READ;
}

package de.mwmrs.nexura.core.content;

import de.mwmrs.nexura.core.persistence.LowercaseEnumConverter;
import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Per-user or per-group rights on one content item (SPEC §5.2, §6.2). */
@Entity
@Table(name = "content_acl")
public class ContentAcl extends PanacheEntityBase {

    public enum PrincipalType {
        USER,
        GROUP;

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

    @Column(name = "can_read")
    public boolean canRead = true;

    @Column(name = "can_write")
    public boolean canWrite;

    @Column(name = "can_delete")
    public boolean canDelete;
}

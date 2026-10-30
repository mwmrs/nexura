package de.mwmrs.nexura.core.editing;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.OffsetDateTime;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** One autosaved state per user and content item, without history (SPEC §5.2). */
@Entity
@Table(name = "content_autosave")
@IdClass(ContentAutosave.Key.class)
public class ContentAutosave extends PanacheEntityBase {

    public record Key(Long contentId, Long userId) implements Serializable {
    }

    @Id
    @Column(name = "content_id")
    public Long contentId;

    @Id
    @Column(name = "user_id")
    public Long userId;

    public String title;

    public String excerpt;

    @JdbcTypeCode(SqlTypes.JSON)
    public JsonNode body;

    @Column(name = "updated_at")
    public OffsetDateTime updatedAt;
}

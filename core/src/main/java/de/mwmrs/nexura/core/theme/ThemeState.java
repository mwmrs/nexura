package de.mwmrs.nexura.core.theme;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Saved settings of a theme. {@code version} is raised by {@code ThemeManager}. */
@Entity
@Table(name = "theme")
public class ThemeState {

    @Id
    public String name;

    @JdbcTypeCode(SqlTypes.JSON)
    public JsonNode settings = JsonNodeFactory.instance.objectNode();

    public long version;

    @Column(name = "updated_at")
    public OffsetDateTime updatedAt;

    @Column(name = "updated_by")
    public Long updatedBy;
}

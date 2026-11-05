package de.mwmrs.nexura.core.plugin;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** State and settings of an installed plugin. {@code version} is raised by {@code PluginManager}. */
@Entity
@Table(name = "plugin")
public class Plugin {

    @Id
    public String id;

    public boolean enabled;

    @JdbcTypeCode(SqlTypes.JSON)
    public JsonNode settings = JsonNodeFactory.instance.objectNode();

    public long version;

    @Column(name = "updated_at")
    public OffsetDateTime updatedAt;

    @Column(name = "updated_by")
    public Long updatedBy;
}

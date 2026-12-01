package de.mwmrs.nexura.core.content;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.OffsetDateTime;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

/**
 * A post or page (SPEC §5.2). Relations are kept as IDs: reads go through {@link ContentService},
 * which applies {@code AccessControl} inside the query.
 */
@Entity
@Table(name = "content")
public class Content extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Convert(converter = ContentType.Converter.class)
    public ContentType type;

    @Convert(converter = ContentStatus.Converter.class)
    public ContentStatus status = ContentStatus.DRAFT;

    @Convert(converter = Visibility.Converter.class)
    public Visibility visibility = Visibility.MEMBERS;

    @Column(name = "acl_inherit")
    public boolean aclInherit;

    public String title;

    public String slug;

    public String excerpt;

    /** ProseMirror document; validated against the block schema before it is stored. */
    @JdbcTypeCode(SqlTypes.JSON)
    public JsonNode body;

    /** Sanitized HTML from the importer (SPEC §7.3); sanitized again when rendered. */
    @Column(name = "body_legacy_html")
    public String bodyLegacyHtml;

    @Column(name = "author_id")
    public Long authorId;

    @Column(name = "parent_id")
    public Long parentId;

    @Column(name = "menu_order")
    public int menuOrder;

    /** Layout variant declared by the theme (SPEC §10.6), or null for the default template. */
    public String layout;

    /** Journalistic format of a post, or null for an ordinary news item and for pages. */
    @Convert(converter = ContentFormat.Converter.class)
    public ContentFormat format;

    @Column(name = "featured_media_id")
    public Long featuredMediaId;

    @Column(name = "comments_enabled")
    public boolean commentsEnabled = true;

    /** title, description, canonical, noindex */
    @JdbcTypeCode(SqlTypes.JSON)
    public JsonNode seo = JsonNodeFactory.instance.objectNode();

    @JdbcTypeCode(SqlTypes.JSON)
    public JsonNode meta = JsonNodeFactory.instance.objectNode();

    @Version
    public long version;

    @Column(name = "updated_by")
    public Long updatedBy;

    @Column(name = "published_at")
    public OffsetDateTime publishedAt;

    @Column(name = "created_at", insertable = false, updatable = false)
    public OffsetDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    public OffsetDateTime updatedAt;
}

package de.mwmrs.nexura.app.testing;

import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.content.AclPermission;
import de.mwmrs.nexura.core.content.Content;
import de.mwmrs.nexura.core.content.ContentAcl;
import de.mwmrs.nexura.core.content.ContentAcl.PrincipalType;
import de.mwmrs.nexura.core.content.ContentStatus;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.content.Visibility;
import de.mwmrs.nexura.core.term.ContentTerm;
import de.mwmrs.nexura.core.term.Taxonomy;
import de.mwmrs.nexura.core.term.Term;
import de.mwmrs.nexura.core.user.AppUser;
import de.mwmrs.nexura.core.user.UserGroup;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Creates test data in its own transaction. Names must be unique across test classes. */
@ApplicationScoped
public class Fixtures {

    private final EntityManager entityManager;

    Fixtures(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Transactional
    public long user(String username, Role role) {
        AppUser user = new AppUser();
        user.username = username;
        user.email = username + "@example.test";
        user.displayName = username;
        user.slug = username;
        user.role = role;
        entityManager.persist(user);
        return user.id;
    }

    @Transactional
    public long group(String name, long... members) {
        UserGroup group = new UserGroup();
        group.name = name;
        entityManager.persist(group);
        for (long member : members) {
            entityManager.createNativeQuery("INSERT INTO user_group_member (group_id, user_id) VALUES (?1, ?2)")
                    .setParameter(1, group.id)
                    .setParameter(2, member)
                    .executeUpdate();
        }
        return group.id;
    }

    @Transactional
    public long term(Taxonomy taxonomy, String slug) {
        Term term = new Term();
        term.taxonomy = taxonomy;
        term.name = slug;
        term.slug = slug;
        entityManager.persist(term);
        return term.id;
    }

    /**
     * A live post or page; {@code parentId} and {@code inherit} only for pages. Published long
     * ago, so fixtures never push seed posts out of front-page and sidebar lists.
     */
    @Transactional
    public long content(ContentType type, String slug, Visibility visibility, long authorId, Long parentId,
            boolean inherit, Long termId) {
        return content(type, slug, visibility, authorId, parentId, inherit, termId, ContentStatus.PUBLISHED,
                OffsetDateTime.parse("2000-01-01T00:00:00Z"));
    }

    @Transactional
    public long content(ContentType type, String slug, Visibility visibility, long authorId, Long parentId,
            boolean inherit, Long termId, ContentStatus status, OffsetDateTime publishedAt) {
        Content content = new Content();
        content.type = type;
        content.slug = slug;
        content.title = slug;
        content.visibility = visibility;
        content.authorId = authorId;
        content.parentId = parentId;
        content.aclInherit = inherit;
        content.status = status;
        content.publishedAt = publishedAt;
        entityManager.persist(content);
        if (termId != null) {
            entityManager.persist(ContentTerm.of(content.id, termId));
        }
        return content.id;
    }

    @Transactional
    public void acl(long contentId, PrincipalType type, long principalId, AclPermission permission) {
        ContentAcl acl = new ContentAcl();
        acl.contentId = contentId;
        acl.principalType = type;
        acl.principalId = principalId;
        acl.permission = permission;
        entityManager.persist(acl);
    }

    /** Moves the publication time, e.g. to let a scheduled item fall due without waiting. */
    @Transactional
    public void publishedAt(long contentId, OffsetDateTime publishedAt) {
        entityManager.createNativeQuery("UPDATE content SET published_at = ?1 WHERE id = ?2")
                .setParameter(1, publishedAt)
                .setParameter(2, contentId)
                .executeUpdate();
    }

    /** Lets content refer to a medium, as saving a document with it will (M4.3). */
    @Transactional
    public void contentMedia(long contentId, UUID mediaId) {
        entityManager.createNativeQuery("INSERT INTO content_media (content_id, media_id)"
                        + " SELECT ?1, id FROM media WHERE public_id = ?2")
                .setParameter(1, contentId)
                .setParameter(2, mediaId)
                .executeUpdate();
    }

    @Transactional
    public void featuredMedia(long contentId, UUID mediaId) {
        entityManager.createNativeQuery("UPDATE content SET featured_media_id = (SELECT id FROM media"
                        + " WHERE public_id = ?2) WHERE id = ?1")
                .setParameter(1, contentId)
                .setParameter(2, mediaId)
                .executeUpdate();
    }

    /** Replaces the stored document of a content item, without rebuilding {@code content_media}. */
    @Transactional
    public void body(long contentId, String json) {
        entityManager.createNativeQuery("UPDATE content SET body = CAST(?2 AS jsonb) WHERE id = ?1")
                .setParameter(1, contentId)
                .setParameter(2, json)
                .executeUpdate();
    }

    /** Marks the medium's alt text as an unchanged AI suggestion (#101). */
    @Transactional
    public void altAi(UUID mediaId) {
        entityManager.createNativeQuery("UPDATE media SET alt_ai = true WHERE public_id = ?1")
                .setParameter(1, mediaId)
                .executeUpdate();
    }

    /** Runs a statement, e.g. to set state that no API leads to; positional parameters ?1, ?2, … */
    @Transactional
    public int sql(String statement, Object... parameters) {
        var query = entityManager.createNativeQuery(statement);
        for (int i = 0; i < parameters.length; i++) {
            query.setParameter(i + 1, parameters[i]);
        }
        return query.executeUpdate();
    }

    /** Storage key of a medium, also of a deleted one. */
    @Transactional
    public String storageKey(UUID mediaId) {
        return (String) entityManager.createNativeQuery("SELECT storage_key FROM media WHERE public_id = ?1")
                .setParameter(1, mediaId)
                .getSingleResult();
    }

    /**
     * A medium without a file in the bucket, for tests that only refer to it. {@code mimeType} is
     * {@code image/jpeg} or {@code application/pdf}; {@code uploadedBy} may be null.
     */
    @Transactional
    public UUID medium(String visibility, String mimeType, Long uploadedBy) {
        UUID id = UUID.randomUUID();
        boolean image = mimeType.startsWith("image/");
        entityManager.createNativeQuery("INSERT INTO media (public_id, storage_key, original_filename, mime_type,"
                        + " size_bytes, sha256, width, height, alt_text, visibility, uploaded_by)"
                        + " VALUES (?1, ?2, 'x', ?3, 1, repeat('0', 64), " + (image ? "1600, 1200" : "NULL, NULL")
                        + ", 'Foto', ?4, CAST(?5 AS bigint))")
                .setParameter(1, id)
                .setParameter(2, "media/" + id + "/original")
                .setParameter(3, mimeType)
                .setParameter(4, visibility)
                .setParameter(5, uploadedBy == null ? null : uploadedBy.toString())
                .executeUpdate();
        return id;
    }

    /** Sets the author photo of a user; null removes it. */
    @Transactional
    public void photo(long userId, UUID mediaId) {
        entityManager.createNativeQuery("UPDATE app_user SET photo_media_id = (SELECT id FROM media"
                        + " WHERE public_id = ?2) WHERE id = ?1")
                .setParameter(1, userId)
                .setParameter(2, mediaId)
                .executeUpdate();
    }
}

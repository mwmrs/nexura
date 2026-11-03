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

    /** Storage key of a medium, also of a deleted one. */
    @Transactional
    public String storageKey(UUID mediaId) {
        return (String) entityManager.createNativeQuery("SELECT storage_key FROM media WHERE public_id = ?1")
                .setParameter(1, mediaId)
                .getSingleResult();
    }
}

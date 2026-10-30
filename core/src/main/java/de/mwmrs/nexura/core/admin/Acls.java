package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.content.ContentAcl.PrincipalType;
import jakarta.persistence.EntityManager;

/** ACL cleanup for deleted principals; {@code content_acl.principal_id} has no foreign key. */
final class Acls {

    private Acls() {
    }

    /**
     * Removes all ACL entries of the user or group. The affected content gets a new version, so
     * that an editor holding the old ACL notices the change.
     */
    static void removePrincipal(EntityManager entityManager, PrincipalType type, long id) {
        entityManager.createQuery("update Content c set c.version = c.version + 1"
                        + " where exists (select 1 from ContentAcl acl where acl.contentId = c.id"
                        + " and acl.principalType = :type and acl.principalId = :id)")
                .setParameter("type", type)
                .setParameter("id", id)
                .executeUpdate();
        entityManager.createQuery("delete from ContentAcl acl"
                        + " where acl.principalType = :type and acl.principalId = :id")
                .setParameter("type", type)
                .setParameter("id", id)
                .executeUpdate();
    }
}

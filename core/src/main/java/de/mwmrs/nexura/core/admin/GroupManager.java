package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.auth.AuthService;
import de.mwmrs.nexura.core.auth.Client;
import de.mwmrs.nexura.core.auth.CurrentSession;
import de.mwmrs.nexura.core.auth.IpHasher;
import de.mwmrs.nexura.core.auth.SecurityEvents;
import de.mwmrs.nexura.core.auth.SecurityEvents.Type;
import de.mwmrs.nexura.core.content.ContentAcl.PrincipalType;
import de.mwmrs.nexura.core.editing.InvalidInputException;
import de.mwmrs.nexura.core.editing.StaleVersionException;
import de.mwmrs.nexura.core.editing.Violation;
import de.mwmrs.nexura.core.user.AppUser;
import de.mwmrs.nexura.core.user.UserGroup;
import de.mwmrs.nexura.core.user.UserGroupMember;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.OptimisticLockException;
import jakarta.transaction.Transactional;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Groups for admins (SPEC §5.1, §15). Memberships decide ACL rights, so every change needs a
 * fresh re-authentication (SPEC §13.3) and is written to the audit log. Deleting a group removes
 * its ACL entries.
 */
@ApplicationScoped
public class GroupManager {

    static final int MAX_NAME = 100;
    static final int MAX_DESCRIPTION = 2000;
    static final int MAX_MEMBERS = 1000;

    private final EntityManager entityManager;
    private final AuthService auth;
    private final SecurityEvents events;
    private final IpHasher ipHasher;

    GroupManager(EntityManager entityManager, AuthService auth, SecurityEvents events, IpHasher ipHasher) {
        this.entityManager = entityManager;
        this.auth = auth;
        this.events = events;
        this.ipHasher = ipHasher;
    }

    /** Groups ordered by name, optionally matching a search in the name. */
    public GroupList list(CurrentSession actor, String search, int page, int size) {
        requireAdmin(actor);
        Lists.checkPage(page, size);
        String like = Lists.likePattern(search);
        String where = like == null ? "1 = 1" : "lower(g.name) like :search escape '\\'";
        var count = entityManager.createQuery("select count(g) from UserGroup g where " + where, Long.class);
        var query = entityManager.createQuery("select g,"
                + " (select count(m) from UserGroupMember m where m.groupId = g.id) from UserGroup g where " + where + " order by lower(g.name), g.id", Object[].class);
        if (like != null) {
            count.setParameter("search", like);
            query.setParameter("search", like);
        }
        List<GroupSummary> items = query.setFirstResult((page - 1) * size).setMaxResults(size).getResultList().stream()
                .map(row -> {
                    UserGroup group = (UserGroup) row[0];
                    return new GroupSummary(group.id, group.name, group.description, (Long) row[1], group.version);
                })
                .toList();
        return new GroupList(items, count.getSingleResult(), page, size);
    }

    public GroupDetail get(CurrentSession actor, long id) {
        requireAdmin(actor);
        return detail(find(id));
    }

    @Transactional
    public GroupDetail create(CurrentSession actor, GroupInput input, Client client) {
        requireAdmin(actor);
        auth.requireFreshReauth(actor);
        UserGroup group = new UserGroup();
        Set<Long> members = validate(group, input);
        entityManager.persist(group);
        entityManager.flush();
        replaceMembers(group.id, members);
        events.record(Type.GROUP_CREATED, actor.userId(), ipHasher.hash(client.ip()),
                Map.of("group_id", group.id, "members", members.stream().sorted().toList()));
        return detail(group);
    }

    /** Replaces name, description and members. */
    @Transactional
    public GroupDetail update(CurrentSession actor, long id, long expectedVersion, GroupInput input, Client client) {
        requireAdmin(actor);
        auth.requireFreshReauth(actor);
        UserGroup group = find(id);
        requireVersion(group, expectedVersion);
        UserGroup draft = new UserGroup();
        draft.id = group.id;
        Set<Long> members = validate(draft, input);
        boolean fieldsChanged = !draft.name.equals(group.name) || !Objects.equals(draft.description, group.description);
        Set<Long> previous = memberIds(id);
        List<Long> added = members.stream().filter(m -> !previous.contains(m)).sorted().toList();
        List<Long> removed = previous.stream().filter(m -> !members.contains(m)).sorted().toList();

        // Members first: their queries would otherwise flush the changed fields outside the try.
        replaceMembers(id, members);
        group.name = draft.name;
        group.description = draft.description;
        try {
            if (fieldsChanged) {
                entityManager.flush();
            } else if (!added.isEmpty() || !removed.isEmpty()) {
                entityManager.lock(group, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
            }
        } catch (OptimisticLockException e) {
            throw new StaleVersionException();
        }

        String ipHash = ipHasher.hash(client.ip());
        if (fieldsChanged) {
            events.record(Type.GROUP_UPDATED, actor.userId(), ipHash, Map.of("group_id", id));
        }
        if (!added.isEmpty() || !removed.isEmpty()) {
            events.record(Type.GROUP_MEMBERS_CHANGED, actor.userId(), ipHash,
                    Map.of("group_id", id, "added", added, "removed", removed));
        }
        return detail(group);
    }

    /** Deletes the group with its memberships and ACL entries. */
    @Transactional
    public void delete(CurrentSession actor, long id, long expectedVersion, Client client) {
        requireAdmin(actor);
        auth.requireFreshReauth(actor);
        UserGroup group = find(id);
        requireVersion(group, expectedVersion);
        List<Long> members = memberIds(id).stream().sorted().toList();
        Acls.removePrincipal(entityManager, PrincipalType.GROUP, id);
        replaceMembers(id, Set.of());
        entityManager.remove(group);
        try {
            entityManager.flush();
        } catch (OptimisticLockException e) {
            throw new StaleVersionException();
        }
        events.record(Type.GROUP_DELETED, actor.userId(), ipHasher.hash(client.ip()),
                Map.of("group_id", id, "members", members));
    }

    // Internals

    private UserGroup find(long id) {
        UserGroup group = entityManager.find(UserGroup.class, id);
        if (group == null) {
            throw new UnknownRecordException("group");
        }
        return group;
    }

    /** Copies name and description onto {@code group} and returns the member IDs. */
    private Set<Long> validate(UserGroup group, GroupInput input) {
        List<Violation> violations = new ArrayList<>();
        String name = input.name() == null ? "" : input.name().strip();
        if (name.isEmpty()) {
            violations.add(new Violation("name", "must not be empty"));
        } else if (name.length() > MAX_NAME) {
            violations.add(new Violation("name", "must have at most " + MAX_NAME + " characters"));
        } else if (entityManager.createQuery("select count(g) from UserGroup g where lower(g.name) = lower(:name)"
                        + " and g.id <> :id", Long.class)
                .setParameter("name", name)
                .setParameter("id", group.id == null ? -1L : group.id)
                .getSingleResult() > 0) {
            violations.add(new Violation("name", "is already used"));
        }
        String description = input.description() == null || input.description().isBlank() ? null
                : input.description().strip();
        if (description != null && description.length() > MAX_DESCRIPTION) {
            violations.add(new Violation("description", "must have at most " + MAX_DESCRIPTION + " characters"));
        }
        Set<Long> members = new LinkedHashSet<>();
        if (input.memberIds() == null) {
            violations.add(new Violation("memberIds", "is required"));
        } else if (input.memberIds().contains(null)) {
            violations.add(new Violation("memberIds", "must not contain empty entries"));
        } else if (input.memberIds().size() > MAX_MEMBERS) {
            violations.add(new Violation("memberIds", "must be at most " + MAX_MEMBERS));
        } else {
            members.addAll(input.memberIds());
            if (!members.isEmpty() && entityManager.createQuery("select count(u) from AppUser u where u.id in :ids",
                            Long.class)
                    .setParameter("ids", members)
                    .getSingleResult() != members.size()) {
                violations.add(new Violation("memberIds", "must refer to existing users"));
            }
        }
        Lists.throwIfAny(violations);
        group.name = name;
        group.description = description;
        return members;
    }

    private Set<Long> memberIds(long groupId) {
        return new HashSet<>(entityManager.createQuery("select m.userId from UserGroupMember m where m.groupId = :id",
                        Long.class)
                .setParameter("id", groupId)
                .getResultList());
    }

    private void replaceMembers(long groupId, Set<Long> members) {
        Set<Long> previous = memberIds(groupId);
        if (previous.equals(members)) {
            return;
        }
        entityManager.createQuery("delete from UserGroupMember m where m.groupId = :id and m.userId not in :keep")
                .setParameter("id", groupId)
                .setParameter("keep", members.isEmpty() ? Set.of(-1L) : members)
                .executeUpdate();
        members.stream().filter(m -> !previous.contains(m))
                .forEach(userId -> entityManager.persist(UserGroupMember.of(groupId, userId)));
    }

    private GroupDetail detail(UserGroup group) {
        List<GroupMember> members = entityManager.createQuery("select u from AppUser u, UserGroupMember m"
                        + " where m.groupId = :id and u.id = m.userId order by lower(u.displayName), u.id",
                        AppUser.class)
                .setParameter("id", group.id)
                .getResultStream()
                .map(u -> new GroupMember(u.id, u.username, u.displayName, u.role, u.active))
                .toList();
        return new GroupDetail(group.id, group.name, group.description, members, group.version);
    }

    private static void requireAdmin(CurrentSession actor) {
        if (actor == null || actor.role() != Role.ADMIN) {
            throw new ActionForbiddenException("manage groups");
        }
    }

    private static void requireVersion(UserGroup group, long expected) {
        if (group.version != expected) {
            throw new StaleVersionException();
        }
    }
}

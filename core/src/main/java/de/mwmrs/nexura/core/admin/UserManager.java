package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.auth.ApiToken;
import de.mwmrs.nexura.core.auth.ApiTokens;
import de.mwmrs.nexura.core.auth.AuthService;
import de.mwmrs.nexura.core.auth.Client;
import de.mwmrs.nexura.core.auth.CurrentSession;
import de.mwmrs.nexura.core.auth.InvitationService;
import de.mwmrs.nexura.core.auth.IpHasher;
import de.mwmrs.nexura.core.auth.OneTimeTokens;
import de.mwmrs.nexura.core.auth.OneTimeTokens.Purpose;
import de.mwmrs.nexura.core.auth.SecurityEvents;
import de.mwmrs.nexura.core.auth.SecurityEvents.Type;
import de.mwmrs.nexura.core.auth.SessionService;
import de.mwmrs.nexura.core.auth.TrustedDevices;
import de.mwmrs.nexura.core.cache.SiteChanged;
import de.mwmrs.nexura.core.content.AccessControl.Condition;
import de.mwmrs.nexura.core.content.ContentAcl.PrincipalType;
import de.mwmrs.nexura.core.editing.InvalidInputException;
import de.mwmrs.nexura.core.editing.Slugs;
import de.mwmrs.nexura.core.editing.StaleVersionException;
import de.mwmrs.nexura.core.editing.Violation;
import de.mwmrs.nexura.core.media.Media;
import de.mwmrs.nexura.core.media.MediaRules;
import de.mwmrs.nexura.core.media.MediaVisibility;
import de.mwmrs.nexura.core.user.AppUser;
import de.mwmrs.nexura.core.user.EmailAddresses;
import de.mwmrs.nexura.core.user.UserGroup;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * User management for admins (SPEC §13.1, §15). Every change needs a fresh re-authentication
 * (SPEC §13.3) and is written to the audit log with the acting admin as {@code by}.
 *
 * <p>Admins cannot change their own role, deactivate, reset or delete themselves; together with
 * locking the acting admin's row, this keeps at least one active admin, even when two admins
 * demote each other at the same time.
 */
@ApplicationScoped
public class UserManager {

    static final int MAX_DISPLAY_NAME = 100;
    private static final Pattern USERNAME = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._-]{0,63}$");

    private final EntityManager entityManager;
    private final AuthService auth;
    private final InvitationService invitations;
    private final SessionService sessions;
    private final TrustedDevices devices;
    private final OneTimeTokens tokens;
    private final SecurityEvents events;
    private final IpHasher ipHasher;
    private final Clock clock;
    private final Event<SiteChanged> siteChanged;
    private final MediaRules mediaRules;
    private final ApiTokens apiTokens;

    UserManager(EntityManager entityManager, AuthService auth, InvitationService invitations,
            SessionService sessions, TrustedDevices devices, OneTimeTokens tokens, SecurityEvents events,
            IpHasher ipHasher, Clock clock, Event<SiteChanged> siteChanged, MediaRules mediaRules,
            ApiTokens apiTokens) {
        this.apiTokens = apiTokens;
        this.mediaRules = mediaRules;
        this.siteChanged = siteChanged;
        this.entityManager = entityManager;
        this.auth = auth;
        this.invitations = invitations;
        this.sessions = sessions;
        this.devices = devices;
        this.tokens = tokens;
        this.events = events;
        this.ipHasher = ipHasher;
        this.clock = clock;
    }

    // Reading

    /** Users ordered by display name, filtered by a search in username, e-mail and name, role and state. */
    public UserList list(CurrentSession actor, String search, Role role, Boolean active, int page, int size) {
        requireAdmin(actor);
        Lists.checkPage(page, size);
        Map<String, Object> parameters = new HashMap<>();
        StringBuilder where = new StringBuilder("1 = 1");
        String like = Lists.likePattern(search);
        if (like != null) {
            where.append(" and (lower(u.username) like :search escape '\\' or lower(u.email) like :search escape '\\'"
                    + " or lower(u.displayName) like :search escape '\\')");
            parameters.put("search", like);
        }
        if (role != null) {
            where.append(" and u.role = :role");
            parameters.put("role", role);
        }
        if (active != null) {
            where.append(" and u.active = :active");
            parameters.put("active", active);
        }
        var count = entityManager.createQuery("select count(u) from AppUser u where " + where, Long.class);
        var query = entityManager.createQuery("from AppUser u where " + where + " order by lower(u.displayName), u.id",
                AppUser.class);
        parameters.forEach((name, value) -> {
            count.setParameter(name, value);
            query.setParameter(name, value);
        });
        List<UserSummary> items = query.setFirstResult((page - 1) * size).setMaxResults(size).getResultList().stream()
                .map(this::summary)
                .toList();
        return new UserList(items, count.getSingleResult(), page, size);
    }

    public UserDetail get(CurrentSession actor, long id) {
        requireAdmin(actor);
        return detail(find(id));
    }

    /** The own author photo. */
    public ProfilePhoto ownPhoto(CurrentSession actor) {
        return new ProfilePhoto(photoPublicId(find(actor.userId())));
    }

    // Writing

    /** Creates an account without password and sends the invitation (SPEC §13.1). */
    public UserDetail invite(CurrentSession actor, InviteInput input, Client client) {
        requireAdmin(actor);
        auth.requireFreshReauth(actor);
        List<Violation> violations = new ArrayList<>();
        String email = email(input.email(), null, violations);
        String displayName = input.displayName() == null || input.displayName().isBlank() ? null
                : displayName(input.displayName(), violations);
        if (input.role() == null) {
            violations.add(new Violation("role", "is required"));
        }
        Lists.throwIfAny(violations);

        long id = invitations.invite(email, displayName, input.role(), actor.userId());
        events.record(Type.USER_CREATED, id, ipHasher.hash(client.ip()),
                Map.of("by", actor.userId(), "role", input.role().code()));
        return detail(find(id));
    }

    /** Sends a new invitation to an account without password; the previous link stops working. */
    public UserDetail resendInvitation(CurrentSession actor, long id) {
        requireAdmin(actor);
        auth.requireFreshReauth(actor);
        AppUser user = find(id);
        if (user.passwordHash != null) {
            throw new InvalidInputException("id", "the account already has a password");
        }
        if (!user.active) {
            throw new InvalidInputException("id", "the account is deactivated");
        }
        invitations.send(id, actor.userId());
        return detail(find(id));
    }

    /**
     * Replaces username, e-mail, display name, slug, role and state. A new e-mail address
     * withdraws open invitation and reset links; deactivating ends all sessions.
     */
    @Transactional
    public UserDetail update(CurrentSession actor, long id, long expectedVersion, UserInput input, Client client) {
        requireAdmin(actor);
        auth.requireFreshReauth(actor);
        AppUser user = lock(actor, id);
        requireVersion(user, expectedVersion);
        boolean self = user.id == actor.userId();

        List<Violation> violations = new ArrayList<>();
        String username = username(input.username(), user.id, violations);
        String email = email(input.email(), user.id, violations);
        String displayName = displayName(input.displayName(), violations);
        String slug = slug(input.slug(), user.id, violations);
        Long photo = photo(mediaViewer(actor), user, input.photoMediaId(), violations);
        if (input.role() == null) {
            violations.add(new Violation("role", "is required"));
        } else if (self && input.role() != user.role) {
            violations.add(new Violation("role", "cannot be changed for your own account"));
        }
        if (input.active() == null) {
            violations.add(new Violation("active", "is required"));
        } else if (self && !input.active()) {
            violations.add(new Violation("active", "you cannot deactivate your own account"));
        }
        Lists.throwIfAny(violations);

        List<String> fields = new ArrayList<>();
        if (!username.equals(user.username)) {
            fields.add("username");
        }
        boolean emailChanged = !email.equalsIgnoreCase(user.email);
        if (!email.equals(user.email)) {
            fields.add("email");
        }
        if (!displayName.equals(user.displayName)) {
            fields.add("display_name");
        }
        if (!slug.equals(user.slug)) {
            fields.add("slug");
        }
        if (!Objects.equals(photo, user.photoMediaId)) {
            fields.add("photo");
        }
        Role previousRole = user.role;
        boolean wasActive = user.active;
        if (fields.isEmpty() && previousRole == input.role() && wasActive == input.active()) {
            return detail(user);
        }
        user.username = username;
        user.email = email;
        user.displayName = displayName;
        user.slug = slug;
        user.photoMediaId = photo;
        user.role = input.role();
        user.active = input.active();
        user.version++;
        entityManager.flush();
        siteChanged.fire(new SiteChanged("user updated"));

        if (emailChanged) {
            for (Purpose purpose : List.of(Purpose.INVITE, Purpose.PASSWORD_RESET, Purpose.EMAIL_CHANGE)) {
                tokens.revoke(user.id, purpose);
            }
        }
        if (wasActive && !user.active) {
            sessions.revokeAll(user.id, null);
            devices.revokeAll(user.id, null);
        }
        String ipHash = ipHasher.hash(client.ip());
        if ((wasActive && !user.active) || previousRole != user.role) {
            revokeApiTokens(user.id, actor, ipHash);
        }
        if (!fields.isEmpty()) {
            events.record(Type.USER_UPDATED, user.id, ipHash, Map.of("by", actor.userId(), "fields", fields));
        }
        if (previousRole != user.role) {
            events.record(Type.ROLE_CHANGED, user.id, ipHash,
                    Map.of("by", actor.userId(), "from", previousRole.code(), "to", user.role.code()));
        }
        if (wasActive != user.active) {
            events.record(user.active ? Type.USER_ACTIVATED : Type.USER_DEACTIVATED, user.id, ipHash,
                    Map.of("by", actor.userId()));
        }
        return detail(user);
    }

    /**
     * Sets or removes the own author photo (SPEC §5.1). Staff only and without re-authentication:
     * the photo is a public image without any effect on access. Raises the version, so that an open
     * admin form does not write back the old photo.
     */
    @Transactional
    public ProfilePhoto updateOwnPhoto(CurrentSession actor, UUID mediaId) {
        if (actor == null || !actor.role().isStaff()) {
            throw new ActionForbiddenException("change the author photo");
        }
        AppUser user = entityManager.find(AppUser.class, actor.userId(), LockModeType.PESSIMISTIC_WRITE);
        if (user == null || !user.active) {
            throw new ActionForbiddenException("change the author photo");
        }
        List<Violation> violations = new ArrayList<>();
        Long photo = photo(mediaViewer(actor), user, mediaId, violations);
        Lists.throwIfAny(violations);
        if (!Objects.equals(photo, user.photoMediaId)) {
            user.photoMediaId = photo;
            user.version++;
            entityManager.flush();
            siteChanged.fire(new SiteChanged("author photo changed"));
        }
        return new ProfilePhoto(photoPublicId(user));
    }

    /** Lifts a temporary lock after failed logins (SPEC §13.4). */
    @Transactional
    public UserDetail unlock(CurrentSession actor, long id, Client client) {
        requireAdmin(actor);
        auth.requireFreshReauth(actor);
        AppUser user = lock(actor, id);
        user.failedLogins = 0;
        user.lockedUntil = null;
        events.record(Type.USER_UNLOCKED, user.id, ipHasher.hash(client.ip()), Map.of("by", actor.userId()));
        return detail(user);
    }

    /**
     * Ends all sessions of the user and withdraws the trust of their devices (SPEC §13.2), so that
     * the next login needs the second factor; for the admin's own account all but the current
     * session, and all devices.
     */
    @Transactional
    public UserDetail revokeSessions(CurrentSession actor, long id, Client client) {
        requireAdmin(actor);
        auth.requireFreshReauth(actor);
        AppUser user = lock(actor, id);
        int count = sessions.revokeAll(user.id, user.id == actor.userId() ? actor.idHash() : null);
        int trusted = devices.revokeAll(user.id, null);
        String ipHash = ipHasher.hash(client.ip());
        events.record(Type.SESSIONS_REVOKED, user.id, ipHash,
                Map.of("by", actor.userId(), "count", count, "trusted_devices", trusted));
        revokeApiTokens(user.id, actor, ipHash);
        return detail(user);
    }

    // API tokens (SPEC §13.6)

    /** The user's API tokens that have not expired. */
    public ApiTokenList apiTokens(CurrentSession actor, long id) {
        requireAdmin(actor);
        AppUser user = find(id);
        return new ApiTokenList(apiTokens.list(user.id).stream().map(UserManager::tokenSummary).toList(),
                ApiTokens.allowed(user.role) && user.active);
    }

    /**
     * Issues an API token for an active author or contributor. The secret is in the answer only;
     * the audit log records name and validity.
     */
    @Transactional
    public ApiTokenCreated issueApiToken(CurrentSession actor, long id, ApiTokenInput input, Client client) {
        requireAdmin(actor);
        auth.requireFreshReauth(actor);
        AppUser user = lock(actor, id);
        List<Violation> violations = new ArrayList<>();
        String name = input.name() == null ? "" : input.name().strip();
        if (name.isEmpty() || name.length() > 100 || name.chars().anyMatch(Character::isISOControl)) {
            violations.add(new Violation("name", "must have 1 to 100 characters"));
        }
        if (input.days() == null || input.days() < 1 || input.days() > ApiTokens.MAX_DAYS) {
            violations.add(new Violation("days", "must be between 1 and " + ApiTokens.MAX_DAYS));
        }
        if (!user.active || !ApiTokens.allowed(user.role)) {
            violations.add(new Violation("id", "only active authors and contributors can have API tokens"));
        }
        Lists.throwIfAny(violations);
        ApiTokens.Issued issued = apiTokens.issue(user.id, name, input.days(), actor.userId());
        entityManager.flush();
        events.record(Type.API_TOKEN_CREATED, user.id, ipHasher.hash(client.ip()),
                Map.of("by", actor.userId(), "token", issued.record().id, "name", name, "days", input.days()));
        return new ApiTokenCreated(issued.token(), tokenSummary(issued.record()));
    }

    /** Revokes one API token of the user. */
    @Transactional
    public void revokeApiToken(CurrentSession actor, long id, long tokenId, Client client) {
        requireAdmin(actor);
        auth.requireFreshReauth(actor);
        AppUser user = lock(actor, id);
        if (!apiTokens.revoke(user.id, tokenId)) {
            throw new UnknownRecordException("api token");
        }
        events.record(Type.API_TOKEN_REVOKED, user.id, ipHasher.hash(client.ip()),
                Map.of("by", actor.userId(), "token", tokenId));
    }

    private void revokeApiTokens(long userId, CurrentSession actor, String ipHash) {
        int count = apiTokens.revokeAll(userId);
        if (count > 0) {
            events.record(Type.API_TOKENS_REVOKED, userId, ipHash, Map.of("by", actor.userId(), "count", count));
        }
    }

    private static ApiTokenSummary tokenSummary(ApiToken token) {
        return new ApiTokenSummary(token.id, token.name, token.createdAt, token.expiresAt, token.lastUsedAt);
    }

    /**
     * Removes the second factor and the recovery codes and ends all sessions. Staff must set up
     * 2FA again at their next login (SPEC §13.2). Not for the admin's own account, which has the
     * account page for that.
     */
    @Transactional
    public UserDetail resetTotp(CurrentSession actor, long id, Client client) {
        requireAdmin(actor);
        auth.requireFreshReauth(actor);
        AppUser user = lock(actor, id);
        if (user.id == actor.userId()) {
            throw new InvalidInputException("id", "use the account page for your own two-factor authentication");
        }
        user.totpEnabled = false;
        user.totpSecret = null;
        user.totpKeyVersion = null;
        user.totpLastStep = null;
        entityManager.flush();
        entityManager.createNativeQuery("DELETE FROM recovery_code WHERE user_id = ?1")
                .setParameter(1, user.id)
                .executeUpdate();
        sessions.revokeAll(user.id, null);
        devices.revokeAll(user.id, null);
        events.record(Type.MFA_RESET, user.id, ipHasher.hash(client.ip()), Map.of("by", actor.userId()));
        return detail(user);
    }

    /**
     * Deletes the account. Content of the user moves to {@code reassignTo}, an active user from
     * contributor up, which is required when there is any; their uploads move along, or keep no
     * uploader without one. The user's ACL entries are removed. The audit log keeps the user ID.
     */
    @Transactional
    public void delete(CurrentSession actor, long id, long expectedVersion, Long reassignTo, Client client) {
        requireAdmin(actor);
        auth.requireFreshReauth(actor);
        if (id == actor.userId()) {
            throw new InvalidInputException("id", "you cannot delete your own account");
        }
        AppUser user = lock(actor, id);
        requireVersion(user, expectedVersion);
        long owned = entityManager.createQuery("select count(c) from Content c where c.authorId = :id", Long.class)
                .setParameter("id", id)
                .getSingleResult();
        if (reassignTo != null) {
            AppUser heir = entityManager.find(AppUser.class, reassignTo);
            if (heir == null || reassignTo == id || !heir.active || !heir.role.isStaff()) {
                throw new InvalidInputException("reassignTo", "must be another active user from contributor up");
            }
        } else if (owned > 0) {
            throw new InvalidInputException("reassignTo", "is required, the user still owns content");
        }

        if (owned > 0) {
            entityManager.createQuery("update Content c set c.authorId = :to, c.version = c.version + 1"
                            + " where c.authorId = :id")
                    .setParameter("to", reassignTo)
                    .setParameter("id", id)
                    .executeUpdate();
        }
        if (reassignTo != null) {
            // Without an heir the database clears media.uploaded_by.
            entityManager.createQuery("update Media m set m.uploadedBy = :to, m.version = m.version + 1"
                            + " where m.uploadedBy = :id")
                    .setParameter("to", reassignTo)
                    .setParameter("id", id)
                    .executeUpdate();
        }
        entityManager.createQuery("update Content c set c.updatedBy = null where c.updatedBy = :id")
                .setParameter("id", id)
                .executeUpdate();
        Acls.removePrincipal(entityManager, PrincipalType.USER, id);
        entityManager.remove(user);
        entityManager.flush();
        siteChanged.fire(new SiteChanged("user deleted"));

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("by", actor.userId());
        details.put("contents", owned);
        if (owned > 0) {
            details.put("reassigned_to", reassignTo);
        }
        events.record(Type.USER_DELETED, id, ipHasher.hash(client.ip()), details);
    }

    // Internals

    private AppUser find(long id) {
        AppUser user = entityManager.find(AppUser.class, id);
        if (user == null) {
            throw new UnknownRecordException("user");
        }
        return user;
    }

    /**
     * Locks the acting admin and the target in ID order and checks that the actor is still an
     * active admin: a concurrent demotion of the actor waits for, or is seen by, this change.
     */
    private AppUser lock(CurrentSession actor, long id) {
        List<AppUser> locked = entityManager.createQuery("from AppUser u where u.id in :ids order by u.id",
                        AppUser.class)
                .setParameter("ids", Stream.of(actor.userId(), id).distinct().toList())
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultList();
        AppUser self = locked.stream().filter(u -> u.id == actor.userId()).findFirst().orElse(null);
        if (self == null || self.role != Role.ADMIN || !self.active) {
            throw new ActionForbiddenException("manage users");
        }
        return locked.stream().filter(u -> u.id == id).findFirst()
                .orElseThrow(() -> new UnknownRecordException("user"));
    }

    private static void requireAdmin(CurrentSession actor) {
        if (actor == null || actor.role() != Role.ADMIN) {
            throw new ActionForbiddenException("manage users");
        }
    }

    private static void requireVersion(AppUser user, long expected) {
        if (user.version != expected) {
            throw new StaleVersionException();
        }
    }

    private String username(String value, long id, List<Violation> violations) {
        String username = value == null ? "" : value.strip();
        if (!USERNAME.matcher(username).matches()) {
            violations.add(new Violation("username", "must have 1 to 64 letters, digits, dots, hyphens or"
                    + " underscores and start with a letter or digit"));
        } else if (entityManager.createQuery("select count(u) from AppUser u where lower(u.username) = lower(:name)"
                        + " and u.id <> :id", Long.class)
                .setParameter("name", username)
                .setParameter("id", id)
                .getSingleResult() > 0) {
            violations.add(new Violation("username", "is already used"));
        }
        return username;
    }

    /** A plausible, unused address; {@code id} is the user to exclude, null for a new one. */
    private String email(String value, Long id, List<Violation> violations) {
        String email = value == null ? "" : value.strip();
        if (!EmailAddresses.plausible(email)) {
            violations.add(new Violation("email", "must be an e-mail address"));
        } else if (entityManager.createQuery("select count(u) from AppUser u where lower(u.email) = lower(:email)"
                        + " and u.id <> :id", Long.class)
                .setParameter("email", email)
                .setParameter("id", id == null ? -1L : id)
                .getSingleResult() > 0) {
            violations.add(new Violation("email", "is already used"));
        }
        return email;
    }

    private static String displayName(String value, List<Violation> violations) {
        String name = value == null ? "" : value.strip();
        if (name.isEmpty()) {
            violations.add(new Violation("displayName", "must not be empty"));
        } else if (name.length() > MAX_DISPLAY_NAME) {
            violations.add(new Violation("displayName", "must have at most " + MAX_DISPLAY_NAME + " characters"));
        } else if (name.chars().anyMatch(Character::isISOControl)) {
            violations.add(new Violation("displayName", "must not contain control characters"));
        }
        return name;
    }

    /** The slug of the author page (SPEC §8.1). */
    private String slug(String value, long id, List<Violation> violations) {
        String slug = value == null ? "" : value.strip();
        if (!Slugs.isValid(slug)) {
            violations.add(new Violation("slug",
                    "must consist of lower-case letters, digits and single hyphens (at most "
                            + Slugs.MAX_LENGTH + " characters)"));
        } else if (entityManager.createQuery("select count(u) from AppUser u where u.slug = :slug and u.id <> :id",
                        Long.class)
                .setParameter("slug", slug)
                .setParameter("id", id)
                .getSingleResult() > 0) {
            violations.add(new Violation("slug", "is already used"));
        }
        return slug;
    }

    /**
     * The author photo to store. A new photo must be a public image that the viewer sees in the media
     * library (the rule for content, SPEC §6.1); the current photo may stay even if it is no longer
     * public, the themes then just do not show it.
     */
    private Long photo(Viewer viewer, AppUser user, UUID value, List<Violation> violations) {
        if (value == null) {
            return null;
        }
        Media media = entityManager.createQuery("from Media m where m.publicId = :id and m.deletedAt is null",
                        Media.class)
                .setParameter("id", value)
                .getResultStream()
                .findFirst()
                .orElse(null);
        if (media != null && media.id.equals(user.photoMediaId)) {
            return media.id;
        }
        Condition visible = mediaRules.libraryVisible(viewer);
        boolean usable = media != null && visible.bind(entityManager.createQuery(
                        "select count(m) from Media m where m.id = :id and " + visible.hql(), Long.class))
                .setParameter("id", media.id)
                .getSingleResult() > 0;
        if (!usable) {
            violations.add(new Violation("photoMediaId", "refers to an unknown medium"));
        } else if (!media.format.isImage()) {
            violations.add(new Violation("photoMediaId", "must be an image"));
        } else if (media.visibility != MediaVisibility.PUBLIC) {
            violations.add(new Violation("photoMediaId", "must be public"));
        } else {
            return media.id;
        }
        return user.photoMediaId;
    }

    /** Without groups: a photo must be public anyway, so media of group content never qualify. */
    private static Viewer mediaViewer(CurrentSession actor) {
        return Viewer.user(actor.userId(), actor.role(), actor.username(), Set.of());
    }

    private UUID photoPublicId(AppUser user) {
        return user.photoMediaId == null ? null : entityManager.createQuery(
                        "select m.publicId from Media m where m.id = :id", UUID.class)
                .setParameter("id", user.photoMediaId)
                .getSingleResult();
    }

    private UserSummary summary(AppUser user) {
        OffsetDateTime lockedUntil = user.lockedUntil != null && user.lockedUntil.isAfter(OffsetDateTime.now(clock))
                ? user.lockedUntil : null;
        return new UserSummary(user.id, user.username, user.email, user.displayName, user.slug, user.role,
                user.active, user.totpEnabled, user.passwordHash == null, lockedUntil, user.lastLoginAt,
                user.createdAt, user.version);
    }

    private UserDetail detail(AppUser user) {
        List<GroupRef> groups = entityManager.createQuery("select g from UserGroup g, UserGroupMember m"
                        + " where m.userId = :id and g.id = m.groupId order by lower(g.name), g.id", UserGroup.class)
                .setParameter("id", user.id)
                .getResultStream()
                .map(g -> new GroupRef(g.id, g.name))
                .toList();
        return new UserDetail(summary(user), groups, sessions.list(user.id).size(), photoPublicId(user));
    }
}

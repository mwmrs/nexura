package de.mwmrs.nexura.core.auth;

import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.user.AppUser;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/**
 * API tokens (SPEC §13.6): machine clients such as n8n act as a user on {@code /api/v1} with
 * {@code Authorization: Bearer nx_…}, without session, CSRF token or second factor. That is why a
 * token works only for active accounts with role {@code author} or {@code contributor}: it can
 * write drafts and read the library, but never manage users, settings or other people's work
 * beyond what that role may do. 256-bit random part, only its SHA-256 is stored, every token
 * expires. Admins issue and revoke them; deactivating the user, changing their role and ending
 * their sessions revoke them all.
 */
@ApplicationScoped
public class ApiTokens {

    /** Prefix of every token, so that it can be recognised in logs and secret scanners. */
    public static final String PREFIX = "nx_";

    /** Longest validity an admin can choose. */
    public static final int MAX_DAYS = 365;

    /** {@code last_used_at} is written at most this often, not on every request. */
    private static final Duration TOUCH_INTERVAL = Duration.ofMinutes(1);

    /** A newly issued token: the secret (shown once) and its stored record. */
    public record Issued(String token, ApiToken record) {
    }

    /** The account a valid token acts for. */
    public record Holder(long tokenId, long userId, String username, Role role) {
    }

    private final EntityManager entityManager;
    private final Clock clock;

    ApiTokens(EntityManager entityManager, Clock clock) {
        this.entityManager = entityManager;
        this.clock = clock;
    }

    /** Roles that may hold API tokens. */
    public static boolean allowed(Role role) {
        return role == Role.AUTHOR || role == Role.CONTRIBUTOR;
    }

    /** Plausible token from a header: prefix plus a Base64url value of 256 bits. */
    public static boolean wellFormed(String token) {
        return token != null && token.startsWith(PREFIX) && token.length() == PREFIX.length() + 43
                && Tokens.wellFormed(token.substring(PREFIX.length()));
    }

    /**
     * The account behind a token: the token exists and has not expired, the user is active and
     * still has a role that may hold tokens. Records the use at most once a minute.
     */
    @Transactional
    public Optional<Holder> resolve(String token) {
        if (!wellFormed(token)) {
            return Optional.empty();
        }
        List<ApiToken> found = entityManager.createQuery("from ApiToken where tokenHash = ?1", ApiToken.class)
                .setParameter(1, Tokens.hash(token))
                .getResultList();
        if (found.isEmpty()) {
            return Optional.empty();
        }
        ApiToken record = found.getFirst();
        OffsetDateTime now = now();
        AppUser user = entityManager.find(AppUser.class, record.userId);
        if (!now.isBefore(record.expiresAt) || user == null || !user.active || !allowed(user.role)) {
            return Optional.empty();
        }
        if (record.lastUsedAt == null || !now.isBefore(record.lastUsedAt.plus(TOUCH_INTERVAL))) {
            record.lastUsedAt = now;
        }
        return Optional.of(new Holder(record.id, user.id, user.username, user.role));
    }

    /** Issues a token for the user; the caller has checked name, validity and role. */
    @Transactional(Transactional.TxType.MANDATORY)
    public Issued issue(long userId, String name, int days, long createdBy) {
        String token = PREFIX + Tokens.random();
        OffsetDateTime now = now();
        ApiToken record = new ApiToken();
        record.userId = userId;
        record.name = name;
        record.tokenHash = Tokens.hash(token);
        record.createdBy = createdBy;
        record.createdAt = now;
        record.expiresAt = now.plusDays(days);
        entityManager.persist(record);
        return new Issued(token, record);
    }

    /** The user's tokens that have not expired, newest first. */
    public List<ApiToken> list(long userId) {
        return entityManager.createQuery("from ApiToken where userId = ?1 and expiresAt > ?2 "
                        + "order by createdAt desc, id desc", ApiToken.class)
                .setParameter(1, userId)
                .setParameter(2, now())
                .getResultList();
    }

    /** Revokes one of the user's tokens; false if there is no such token. */
    @Transactional
    public boolean revoke(long userId, long tokenId) {
        return entityManager.createQuery("delete from ApiToken where userId = ?1 and id = ?2")
                .setParameter(1, userId)
                .setParameter(2, tokenId)
                .executeUpdate() > 0;
    }

    /** Revokes all tokens of the user. */
    @Transactional
    public int revokeAll(long userId) {
        return entityManager.createQuery("delete from ApiToken where userId = ?1")
                .setParameter(1, userId)
                .executeUpdate();
    }

    /** Deletes expired tokens; called by the scheduler. */
    @Transactional
    public int purgeExpired() {
        return entityManager.createQuery("delete from ApiToken where expiresAt <= ?1")
                .setParameter(1, now())
                .executeUpdate();
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(clock);
    }
}

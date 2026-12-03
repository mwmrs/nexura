package de.mwmrs.nexura.core.auth;

import de.mwmrs.nexura.core.config.NexuraConfig;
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
 * Server-side sessions (SPEC §13.3): 256-bit random tokens in the cookie, SHA-256 in the
 * database, idle and absolute timeout, new ID after login and after the second factor.
 */
@ApplicationScoped
public class SessionService {

    /** {@code last_seen_at} is written at most this often, not on every request. */
    static final Duration TOUCH_INTERVAL = Duration.ofSeconds(60);
    private static final int USER_AGENT_LENGTH = 256;

    /** A new session: the token for the cookie and the stored row. */
    public record Issued(String token, UserSession session) {
    }

    private final EntityManager entityManager;
    private final NexuraConfig.Auth config;
    private final Clock clock;

    SessionService(EntityManager entityManager, NexuraConfig config, Clock clock) {
        this.entityManager = entityManager;
        this.config = config.auth();
        this.clock = clock;
    }

    /**
     * A new session after the password step.
     *
     * @param mfaVerified     the account has no second factor, or a trusted device skipped it
     * @param reauthConfirmed counts as a fresh confirmation for sensitive actions; false for a
     *                        trusted device, where only the password was confirmed
     */
    @Transactional
    public Issued create(AppUser user, boolean mfaVerified, boolean reauthConfirmed, String ipHash,
            String userAgent) {
        String token = Tokens.random();
        OffsetDateTime now = now();
        UserSession session = new UserSession();
        session.idHash = Tokens.hash(token);
        session.userId = user.id;
        session.createdAt = now;
        session.lastSeenAt = now;
        session.expiresAt = now.plus(config.absoluteTimeout());
        session.ipHash = ipHash;
        session.userAgent = userAgent == null ? null
                : userAgent.substring(0, Math.min(userAgent.length(), USER_AGENT_LENGTH));
        session.mfaVerified = mfaVerified;
        // The password was just confirmed; with 2FA pending the session is not usable anyway.
        session.reauthAt = reauthConfirmed ? now : null;
        entityManager.persist(session);
        return new Issued(token, session);
    }

    /**
     * The valid session for a cookie token, with its user; expired sessions and sessions of
     * inactive users are deleted. Refreshes {@code last_seen_at} at most once a minute.
     */
    @Transactional
    public Optional<CurrentSession> resolve(String token) {
        if (!Tokens.wellFormed(token)) {
            return Optional.empty();
        }
        UserSession session = entityManager.find(UserSession.class, Tokens.hash(token));
        if (session == null) {
            return Optional.empty();
        }
        AppUser user = entityManager.find(AppUser.class, session.userId);
        OffsetDateTime now = now();
        if (user == null || !user.active || !now.isBefore(session.expiresAt)
                || !now.isBefore(session.lastSeenAt.plus(config.idleTimeout()))) {
            entityManager.remove(session);
            return Optional.empty();
        }
        if (!now.isBefore(session.lastSeenAt.plus(TOUCH_INTERVAL))) {
            session.lastSeenAt = now;
        }
        return Optional.of(current(session, user));
    }

    /**
     * Replaces the session by a new one with a new token (SPEC §13.3: new ID after login and
     * after 2FA). Creation time and absolute timeout are kept.
     */
    @Transactional
    public Issued rotate(String idHash, boolean mfaVerified) {
        UserSession old = entityManager.find(UserSession.class, idHash);
        if (old == null) {
            throw new IllegalStateException("session does not exist");
        }
        String token = Tokens.random();
        UserSession session = new UserSession();
        session.idHash = Tokens.hash(token);
        session.userId = old.userId;
        session.createdAt = old.createdAt;
        session.lastSeenAt = now();
        session.expiresAt = old.expiresAt;
        session.ipHash = old.ipHash;
        session.userAgent = old.userAgent;
        session.mfaVerified = mfaVerified;
        session.reauthAt = mfaVerified ? now() : old.reauthAt;
        entityManager.remove(old);
        entityManager.flush();
        entityManager.persist(session);
        return new Issued(token, session);
    }

    /** Marks a fresh confirmation of password (and second factor) for sensitive actions. */
    @Transactional
    public void confirmReauth(String idHash) {
        UserSession session = entityManager.find(UserSession.class, idHash);
        if (session != null) {
            session.reauthAt = now();
        }
    }

    /** True if the last confirmation is recent enough for a sensitive action (SPEC §13.3). */
    public boolean reauthFresh(CurrentSession session) {
        return session.reauthAt() != null && now().isBefore(session.reauthAt().plus(config.reauthWindow()));
    }

    @Transactional
    public void setPendingTotpSecret(String idHash, byte[] encrypted) {
        UserSession session = entityManager.find(UserSession.class, idHash);
        if (session != null) {
            session.pendingTotpSecret = encrypted;
        }
    }

    public Optional<byte[]> pendingTotpSecret(String idHash) {
        UserSession session = entityManager.find(UserSession.class, idHash);
        return Optional.ofNullable(session).map(s -> s.pendingTotpSecret);
    }

    /** Active sessions of a user, newest first (for the account page). */
    public List<UserSession> list(long userId) {
        return entityManager.createQuery(
                        "from UserSession where userId = ?1 and expiresAt > ?2 and lastSeenAt > ?3 "
                                + "order by lastSeenAt desc", UserSession.class)
                .setParameter(1, userId)
                .setParameter(2, now())
                .setParameter(3, now().minus(config.idleTimeout()))
                .getResultList();
    }

    /** Ends one session of the user; false if it does not belong to them. */
    @Transactional
    public boolean revoke(long userId, String idHash) {
        return entityManager.createQuery("delete from UserSession where userId = ?1 and idHash = ?2")
                .setParameter(1, userId)
                .setParameter(2, idHash)
                .executeUpdate() > 0;
    }

    /** Ends all sessions of the user except {@code keepIdHash} (null: all). Returns the count. */
    @Transactional
    public int revokeAll(long userId, String keepIdHash) {
        return entityManager.createQuery("delete from UserSession where userId = ?1 and idHash <> ?2")
                .setParameter(1, userId)
                .setParameter(2, keepIdHash == null ? "" : keepIdHash)
                .executeUpdate();
    }

    /** Deletes expired and idle sessions; called by the scheduler. */
    @Transactional
    public int purgeExpired() {
        return entityManager.createQuery("delete from UserSession where expiresAt <= ?1 or lastSeenAt <= ?2")
                .setParameter(1, now())
                .setParameter(2, now().minus(config.idleTimeout()))
                .executeUpdate();
    }

    static CurrentSession current(UserSession session, AppUser user) {
        return new CurrentSession(session.idHash, user.id, user.username, user.role,
                SessionState.of(session, user), user.totpEnabled, session.reauthAt);
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(clock);
    }
}

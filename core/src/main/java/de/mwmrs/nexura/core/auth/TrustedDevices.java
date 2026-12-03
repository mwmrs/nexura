package de.mwmrs.nexura.core.auth;

import de.mwmrs.nexura.core.config.NexuraConfig;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * "Trust this device" (SPEC §13.2): after the second factor a browser may get a cookie that skips
 * the TOTP step of later logins of the same account, never the password and never the
 * confirmation before sensitive actions. 256-bit token in the cookie, SHA-256 in the database,
 * fixed expiry. Password change and reset, changes to the second factor and ending sessions by an
 * admin or "sign out everywhere else" withdraw the trust.
 */
@ApplicationScoped
public class TrustedDevices {

    private static final int USER_AGENT_LENGTH = 256;

    /** A newly trusted device: the token for the cookie and how long it stays valid. */
    public record Issued(String token, Duration validity) {
    }

    private final EntityManager entityManager;
    private final Duration validity;
    private final Clock clock;

    TrustedDevices(EntityManager entityManager, NexuraConfig config, Clock clock) {
        this.entityManager = entityManager;
        this.validity = config.auth().trustedDevice();
        this.clock = clock;
    }

    /** True if users may trust a device (the configured validity is positive). */
    public boolean enabled() {
        return validity.isPositive();
    }

    /** Validity in whole days, for the checkbox label; 0 if the option is off. */
    public long days() {
        return enabled() ? Math.max(1, validity.toDays()) : 0;
    }

    /**
     * Trusts the browser for the user. A device token the browser already had is replaced (the
     * cookie holds one token, the old row would be unreachable).
     */
    @Transactional(Transactional.TxType.MANDATORY)
    public Issued trust(long userId, String previousToken, String userAgent) {
        if (Tokens.wellFormed(previousToken)) {
            entityManager.createQuery("delete from TrustedDevice where idHash = ?1")
                    .setParameter(1, Tokens.hash(previousToken))
                    .executeUpdate();
        }
        String token = Tokens.random();
        OffsetDateTime now = now();
        TrustedDevice device = new TrustedDevice();
        device.idHash = Tokens.hash(token);
        device.userId = userId;
        device.createdAt = now;
        device.expiresAt = now.plus(validity);
        device.userAgent = userAgent == null ? null
                : userAgent.substring(0, Math.min(userAgent.length(), USER_AGENT_LENGTH));
        entityManager.persist(device);
        return new Issued(token, validity);
    }

    /**
     * True if the token belongs to a trusted, unexpired device of this user; records the use. A
     * token of another account or an expired one simply does not count. Must run in the login
     * transaction that holds the user's row lock, so that a concurrent revocation wins.
     */
    @Transactional(Transactional.TxType.MANDATORY)
    public boolean use(long userId, String token) {
        if (!enabled() || !Tokens.wellFormed(token)) {
            return false;
        }
        TrustedDevice device = entityManager.find(TrustedDevice.class, Tokens.hash(token));
        if (device == null || device.userId != userId || !now().isBefore(device.expiresAt)) {
            return false;
        }
        device.lastUsedAt = now();
        return true;
    }

    /** The hash of a cookie token (to mark the current device), or null. */
    public static String idHash(String token) {
        return Tokens.wellFormed(token) ? Tokens.hash(token) : null;
    }

    /** The user's trusted devices that have not expired, newest first (account page). */
    public List<TrustedDevice> list(long userId) {
        return entityManager.createQuery("from TrustedDevice where userId = ?1 and expiresAt > ?2 "
                        + "order by createdAt desc", TrustedDevice.class)
                .setParameter(1, userId)
                .setParameter(2, now())
                .getResultList();
    }

    /** Withdraws the trust of one of the user's devices; false if it is not theirs. */
    @Transactional
    public boolean revoke(long userId, String idHash) {
        return entityManager.createQuery("delete from TrustedDevice where userId = ?1 and idHash = ?2")
                .setParameter(1, userId)
                .setParameter(2, idHash)
                .executeUpdate() > 0;
    }

    /** Withdraws the trust of all devices of the user except {@code keepIdHash} (null: all). */
    @Transactional
    public int revokeAll(long userId, String keepIdHash) {
        return entityManager.createQuery("delete from TrustedDevice where userId = ?1 and idHash <> ?2")
                .setParameter(1, userId)
                .setParameter(2, keepIdHash == null ? "" : keepIdHash)
                .executeUpdate();
    }

    /** Deletes expired devices; called by the scheduler. */
    @Transactional
    public int purgeExpired() {
        return entityManager.createQuery("delete from TrustedDevice where expiresAt <= ?1")
                .setParameter(1, now())
                .executeUpdate();
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(clock);
    }
}

package de.mwmrs.nexura.core.auth;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * One-time tokens (SPEC §5.1 {@code one_time_token}): 256 bit random, stored as SHA-256, bound to
 * a purpose, usable once until they expire. A new token replaces the open ones of the same user,
 * purpose and target.
 */
@ApplicationScoped
public class OneTimeTokens {

    public enum Purpose {
        INVITE, PASSWORD_RESET, EMAIL_CHANGE, PREVIEW;

        String code() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private final EntityManager entityManager;
    private final Clock clock;

    OneTimeTokens(EntityManager entityManager, Clock clock) {
        this.entityManager = entityManager;
        this.clock = clock;
    }

    /** Issues a token and returns it; only its hash is stored. */
    @Transactional
    public String issue(long userId, Purpose purpose, Duration validity) {
        return issue(userId, purpose, null, validity);
    }

    /** Issues a token for a target (e.g. the content of a preview); only its hash is stored. */
    @Transactional
    public String issue(long userId, Purpose purpose, Long targetId, Duration validity) {
        return issue(userId, purpose, targetId, null, validity);
    }

    /** Issues an {@link Purpose#EMAIL_CHANGE} token that carries the new address until it is confirmed. */
    @Transactional
    public String issueEmailChange(long userId, String newEmail, Duration validity) {
        return issue(userId, Purpose.EMAIL_CHANGE, null, newEmail, validity);
    }

    private String issue(long userId, Purpose purpose, Long targetId, String newEmail, Duration validity) {
        entityManager.createNativeQuery("DELETE FROM one_time_token WHERE user_id = ?1 AND purpose = ?2 "
                        + "AND target_id IS NOT DISTINCT FROM CAST(?3 AS bigint) AND used_at IS NULL")
                .setParameter(1, userId)
                .setParameter(2, purpose.code())
                .setParameter(3, targetId)
                .executeUpdate();
        String token = Tokens.random();
        OffsetDateTime now = now();
        entityManager.createNativeQuery("INSERT INTO one_time_token (token_hash, user_id, purpose, target_id, "
                        + "new_email, created_at, expires_at) VALUES (?1, ?2, ?3, CAST(?4 AS bigint), CAST(?5 AS text), ?6, ?7)")
                .setParameter(1, Tokens.hash(token))
                .setParameter(2, userId)
                .setParameter(3, purpose.code())
                .setParameter(4, targetId)
                .setParameter(5, newEmail)
                .setParameter(6, now)
                .setParameter(7, now.plus(validity))
                .executeUpdate();
        return token;
    }

    /** Withdraws the open tokens of the user for this purpose. */
    @Transactional
    public void revoke(long userId, Purpose purpose) {
        entityManager.createNativeQuery("DELETE FROM one_time_token WHERE user_id = ?1 AND purpose = ?2 AND used_at IS NULL")
                .setParameter(1, userId)
                .setParameter(2, purpose.code())
                .executeUpdate();
    }

    /** The user of a valid, unused token, without using it up. */
    @Transactional
    public Optional<Long> peek(String token, Purpose purpose) {
        if (!Tokens.wellFormed(token)) {
            return Optional.empty();
        }
        List<?> ids = entityManager.createNativeQuery("SELECT user_id FROM one_time_token "
                        + "WHERE token_hash = ?1 AND purpose = ?2 AND used_at IS NULL AND expires_at > ?3")
                .setParameter(1, Tokens.hash(token))
                .setParameter(2, purpose.code())
                .setParameter(3, now())
                .getResultList();
        return ids.stream().findFirst().map(id -> ((Number) id).longValue());
    }

    /**
     * The target of a valid, unused token that belongs to the user, without using it up (a preview
     * can be reloaded while it is valid).
     */
    @Transactional
    public Optional<Long> target(String token, Purpose purpose, long userId) {
        if (!Tokens.wellFormed(token)) {
            return Optional.empty();
        }
        List<?> ids = entityManager.createNativeQuery("SELECT target_id FROM one_time_token WHERE token_hash = ?1 "
                        + "AND purpose = ?2 AND user_id = ?3 AND target_id IS NOT NULL AND used_at IS NULL AND expires_at > ?4")
                .setParameter(1, Tokens.hash(token))
                .setParameter(2, purpose.code())
                .setParameter(3, userId)
                .setParameter(4, now())
                .getResultList();
        return ids.stream().findFirst().map(id -> ((Number) id).longValue());
    }

    /** Uses the token up (atomically) and returns its user; empty if it is invalid, expired or used. */
    @Transactional
    public Optional<Long> consume(String token, Purpose purpose) {
        if (!Tokens.wellFormed(token)) {
            return Optional.empty();
        }
        List<?> ids = entityManager.createNativeQuery("UPDATE one_time_token SET used_at = ?3 "
                        + "WHERE token_hash = ?1 AND purpose = ?2 AND used_at IS NULL AND expires_at > ?3 RETURNING user_id")
                .setParameter(1, Tokens.hash(token))
                .setParameter(2, purpose.code())
                .setParameter(3, now())
                .getResultList();
        return ids.stream().findFirst().map(id -> ((Number) id).longValue());
    }

    /** User and new address of an e-mail change token. */
    public record EmailChange(long userId, String newEmail) {
    }

    /** Uses an {@link Purpose#EMAIL_CHANGE} token up (atomically); empty if it is invalid, expired or used. */
    @Transactional
    public Optional<EmailChange> consumeEmailChange(String token) {
        if (!Tokens.wellFormed(token)) {
            return Optional.empty();
        }
        List<?> rows = entityManager.createNativeQuery("UPDATE one_time_token SET used_at = ?2 WHERE token_hash = ?1 "
                        + "AND purpose = 'email_change' AND used_at IS NULL AND expires_at > ?2 "
                        + "RETURNING user_id, new_email")
                .setParameter(1, Tokens.hash(token))
                .setParameter(2, now())
                .getResultList();
        return rows.stream().findFirst().map(row -> {
            Object[] columns = (Object[]) row;
            return new EmailChange(((Number) columns[0]).longValue(), (String) columns[1]);
        });
    }

    /** True if the user has an open token of this purpose issued less than {@code age} ago. */
    @Transactional
    public boolean openSince(long userId, Purpose purpose, Duration age) {
        return ((Number) entityManager.createNativeQuery("SELECT count(*) FROM one_time_token "
                        + "WHERE user_id = ?1 AND purpose = ?2 AND used_at IS NULL AND expires_at > ?3 AND created_at > ?4")
                .setParameter(1, userId)
                .setParameter(2, purpose.code())
                .setParameter(3, now())
                .setParameter(4, now().minus(age))
                .getSingleResult()).longValue() > 0;
    }

    /** Deletes expired and used tokens; called by the scheduler. */
    @Transactional
    public int purge() {
        return entityManager.createNativeQuery("DELETE FROM one_time_token WHERE expires_at <= ?1 OR used_at IS NOT NULL")
                .setParameter(1, now())
                .executeUpdate();
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(clock);
    }
}

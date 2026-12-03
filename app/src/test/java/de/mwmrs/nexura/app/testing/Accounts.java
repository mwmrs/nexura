package de.mwmrs.nexura.app.testing;

import com.eatthepath.otp.TimeBasedOneTimePasswordGenerator;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.auth.KeyRing;
import de.mwmrs.nexura.core.auth.PasswordHasher;
import de.mwmrs.nexura.core.auth.Tokens;
import de.mwmrs.nexura.core.auth.TotpService;
import de.mwmrs.nexura.core.auth.UserSession;
import de.mwmrs.nexura.core.user.AppUser;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import javax.crypto.spec.SecretKeySpec;

/** Accounts with password (and TOTP) for login tests, and TOTP codes for them. */
@ApplicationScoped
public class Accounts {

    public static final String PASSWORD = "ein sehr langes testpasswort";

    private final EntityManager entityManager;
    private final PasswordHasher hasher;
    private final TotpService totp;
    private final TimeBasedOneTimePasswordGenerator generator = new TimeBasedOneTimePasswordGenerator(Duration.ofSeconds(30));

    Accounts(EntityManager entityManager, PasswordHasher hasher, TotpService totp) {
        this.entityManager = entityManager;
        this.hasher = hasher;
        this.totp = totp;
    }

    /** A user with {@link #PASSWORD}; with {@code withTotp} also with 2FA enabled. Names must be unique. */
    @Transactional
    public long create(String username, Role role, boolean withTotp) {
        AppUser user = new AppUser();
        user.username = username;
        user.email = username + "@example.test";
        user.displayName = username;
        user.slug = username;
        user.role = role;
        user.passwordHash = hasher.hash(PASSWORD);
        user.passwordScheme = "argon2id";
        entityManager.persist(user);
        entityManager.flush();
        if (withTotp) {
            user.totpSecret = totp.encrypt(totp.newSecret(), user.id);
            user.totpKeyVersion = KeyRing.TOTP_KEY_VERSION;
            user.totpEnabled = true;
        }
        return user.id;
    }

    /**
     * A user as the WordPress importer creates it (SPEC §13.5): the imported hash and scheme, and
     * for roles above member the obligation to choose a new password.
     */
    @Transactional
    public long createImported(String username, Role role, String hash, String scheme) {
        AppUser user = new AppUser();
        user.username = username;
        user.email = username + "@example.test";
        user.displayName = username;
        user.slug = username;
        user.role = role;
        user.passwordHash = hash;
        user.passwordScheme = scheme;
        user.mustChangePassword = role.isStaff();
        entityManager.persist(user);
        return user.id;
    }

    /** A browser with a complete session of the user, created with 2FA by {@link #create}. */
    public Browser signedIn(String username, long id) {
        Browser browser = new Browser();
        browser.login(username, PASSWORD, "/admin/");
        browser.get("/login/2fa");
        browser.post("/login/2fa", "code", code(id), "next", "/admin/");
        if (browser.get("/api/v1/auth/me").statusCode() != 200) {
            throw new AssertionError("sign-in failed for " + username);
        }
        return browser;
    }

    @Transactional
    public void deactivate(long id) {
        entityManager.find(AppUser.class, id).active = false;
    }

    /** Locks the account as after repeated failed logins. */
    @Transactional
    public void lockOut(long id) {
        AppUser user = entityManager.find(AppUser.class, id);
        user.failedLogins = 5;
        user.lockedUntil = OffsetDateTime.now().plusHours(1);
    }

    @Transactional
    public AppUser user(long id) {
        AppUser user = entityManager.find(AppUser.class, id);
        entityManager.detach(user);
        return user;
    }

    /** A valid, not yet used TOTP code of the user (the next free step of the ±1 window). */
    @Transactional
    public String code(long userId) {
        AppUser user = entityManager.find(AppUser.class, userId);
        return code(totp.decrypt(user.totpSecret, userId), user.totpLastStep);
    }

    /** Code for the secret of the 2FA setup that is pending in a session. */
    @Transactional
    public String pendingSetupCode(String sessionIdHash, long userId) {
        UserSession session = entityManager.find(UserSession.class, sessionIdHash);
        return code(totp.decrypt(session.pendingTotpSecret, userId), null);
    }

    @Transactional
    public List<UserSession> sessions(long userId) {
        return entityManager.createQuery("from UserSession where userId = ?1", UserSession.class)
                .setParameter(1, userId)
                .getResultList();
    }

    /** Hashes of the user's trusted devices (SPEC §13.2). */
    @Transactional
    public List<String> trustedDevices(long userId) {
        return entityManager.createQuery("select idHash from TrustedDevice where userId = ?1", String.class)
                .setParameter(1, userId)
                .getResultList();
    }

    /** A trusted device of the user, stored directly (without using a TOTP code); returns its token. */
    @Transactional
    public String trustDevice(long userId) {
        String token = Tokens.random();
        entityManager.createNativeQuery("INSERT INTO trusted_device (id_hash, user_id, created_at, expires_at) "
                        + "VALUES (?1, ?2, now(), now() + interval '30 days')")
                .setParameter(1, Tokens.hash(token))
                .setParameter(2, userId)
                .executeUpdate();
        return token;
    }

    /** Lets the trust of the user's devices end. */
    @Transactional
    public void expireTrustedDevices(long userId) {
        entityManager.createNativeQuery("UPDATE trusted_device SET expires_at = now() - interval '1 minute' "
                        + "WHERE user_id = ?1")
                .setParameter(1, userId)
                .executeUpdate();
    }

    /** Moves the session's timestamps into the past, to test timeouts. */
    @Transactional
    public void age(String sessionIdHash, Duration idle, Duration sinceLogin) {
        UserSession session = entityManager.find(UserSession.class, sessionIdHash);
        session.lastSeenAt = session.lastSeenAt.minus(idle);
        session.expiresAt = session.expiresAt.minus(sinceLogin);
        session.reauthAt = session.reauthAt == null ? null : session.reauthAt.minus(idle);
    }

    /** Lets the user's one-time tokens (invitations, resets, previews) expire. */
    @Transactional
    public void expireTokens(long userId) {
        entityManager.createNativeQuery("UPDATE one_time_token SET expires_at = now() - interval '1 minute' "
                        + "WHERE user_id = ?1")
                .setParameter(1, userId)
                .executeUpdate();
    }

    /** Deactivates all admins who can sign in (for bootstrap tests); returns them for {@link #activate}. */
    @Transactional
    public List<Long> deactivateAdmins() {
        List<AppUser> admins = entityManager.createQuery(
                        "from AppUser where role = ?1 and active = true and passwordHash is not null", AppUser.class)
                .setParameter(1, Role.ADMIN)
                .getResultList();
        admins.forEach(a -> a.active = false);
        return admins.stream().map(a -> a.id).toList();
    }

    @Transactional
    public void activate(List<Long> ids) {
        ids.forEach(id -> entityManager.find(AppUser.class, id).active = true);
    }

    @Transactional
    public long countByEmail(String email) {
        return entityManager.createQuery("select count(u) from AppUser u where lower(u.email) = lower(?1)", Long.class)
                .setParameter(1, email)
                .getSingleResult();
    }

    @Transactional
    public long events(long userId, String type) {
        return ((Number) entityManager.createNativeQuery(
                        "SELECT count(*) FROM security_event WHERE user_id = ?1 AND type = ?2")
                .setParameter(1, userId)
                .setParameter(2, type)
                .getSingleResult()).longValue();
    }

    private String code(byte[] secret, Long lastStep) {
        long now = Instant.now().getEpochSecond() / 30;
        long step = lastStep == null ? now : Math.max(now - 1, lastStep + 1);
        if (step > now + 1) {
            throw new IllegalStateException("no unused TOTP step left in the window; use another user");
        }
        try {
            return String.format("%06d", generator.generateOneTimePassword(new SecretKeySpec(secret, "HmacSHA1"),
                    Instant.ofEpochSecond(step * 30)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}

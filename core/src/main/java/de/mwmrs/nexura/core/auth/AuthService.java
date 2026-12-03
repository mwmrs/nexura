package de.mwmrs.nexura.core.auth;

import de.mwmrs.nexura.core.auth.LoginThrottle.Action;
import de.mwmrs.nexura.core.auth.SecurityEvents.Type;
import de.mwmrs.nexura.core.setting.SettingsService;
import de.mwmrs.nexura.core.user.AppUser;
import de.mwmrs.nexura.core.user.UserRepository;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import org.jboss.logging.Logger;

/**
 * Login and the second factor (SPEC §13): password check with throttling and account lock,
 * TOTP or recovery code, mandatory 2FA setup and password change, re-authentication, logout.
 *
 * <p>Password hashes are computed outside of database transactions, so that a slow hash never
 * holds a connection. Failures look the same to the client whatever the cause.
 */
@ApplicationScoped
public class AuthService {

    public static final String LOGIN_FAILED =
            "Anmeldung fehlgeschlagen. Benutzername oder Passwort sind falsch, oder das Konto ist vorübergehend gesperrt.";
    public static final String CODE_FAILED = "Der Code ist ungültig oder abgelaufen.";
    static final String SCHEME = PasswordHasher.ARGON2ID;
    private static final int MAX_INPUT = 1024;

    /** Fixed format for Fail2ban (SPEC §13.4); the real IP only in the log, the hash in the database. */
    private static final Logger FAILURES = Logger.getLogger("nexura.auth.failure");

    private final EntityManager entityManager;
    private final UserRepository users;
    private final PasswordHasher hasher;
    private final LoginThrottle throttle;
    private final IpHasher ipHasher;
    private final SessionService sessions;
    private final TrustedDevices devices;
    private final TotpService totp;
    private final SecurityEvents events;
    private final SettingsService settings;
    private final Clock clock;

    AuthService(EntityManager entityManager, UserRepository users, PasswordHasher hasher, LoginThrottle throttle,
            IpHasher ipHasher, SessionService sessions, TrustedDevices devices, TotpService totp,
            SecurityEvents events, SettingsService settings, Clock clock) {
        this.entityManager = entityManager;
        this.users = users;
        this.hasher = hasher;
        this.throttle = throttle;
        this.ipHasher = ipHasher;
        this.sessions = sessions;
        this.devices = devices;
        this.totp = totp;
        this.events = events;
        this.settings = settings;
        this.clock = clock;
    }

    /** What the login step needs to know about an account, read in a short transaction. */
    private record Candidate(long id, String passwordHash, String scheme, OffsetDateTime lockedUntil) {
    }

    // --- Password ----------------------------------------------------------------------------

    /**
     * Step 1: username (or e-mail) and password. Creates a session in the state that follows. A
     * trusted device of the account ({@code deviceToken}, SPEC §13.2) skips the second factor, but
     * the session still needs a full re-authentication before sensitive actions.
     */
    public AuthResult login(String login, String password, String deviceToken, Client client) {
        String ipHash = ipHasher.hash(client.ip());
        if (login == null || password == null || login.isBlank() || login.length() > 254
                || password.length() > MAX_INPUT) {
            return fail(null, ipHash, client, "invalid_input");
        }
        if (throttle.blocked(Action.LOGIN, ipHash)) {
            return fail(null, ipHash, client, "throttled");
        }
        Optional<Candidate> candidate = QuarkusTransaction.requiringNew().call(() -> users
                .findActiveByLogin(login.strip())
                .map(u -> new Candidate(u.id, u.passwordHash, u.passwordScheme, u.lockedUntil)));
        if (candidate.isEmpty() || candidate.get().passwordHash == null) {
            hasher.verifyDummy(password);
            throttle.record(Action.LOGIN, ipHash);
            return fail(candidate.map(Candidate::id).orElse(null), ipHash, client, "bad_credentials");
        }
        Candidate c = candidate.get();
        if (c.lockedUntil != null && now().isBefore(c.lockedUntil)) {
            hasher.verifyDummy(password);
            return fail(c.id, ipHash, client, "locked");
        }
        // Hashes imported from WordPress (SPEC §13.5) are checked once and replaced by Argon2id.
        boolean valid = hasher.verify(password, c.passwordHash, c.scheme);
        if (!valid) {
            throttle.record(Action.LOGIN, ipHash);
            recordFailure(c.id, ipHash);
            return fail(c.id, ipHash, client, "bad_credentials");
        }
        String rehash = hasher.needsRehash(c.passwordHash, c.scheme) ? hasher.hash(password) : null;
        return QuarkusTransaction.requiringNew().call(() -> {
            AppUser user = entityManager.find(AppUser.class, c.id, LockModeType.PESSIMISTIC_WRITE);
            user.failedLogins = 0;
            user.lockedUntil = null;
            if (rehash != null && c.passwordHash.equals(user.passwordHash)) {
                user.passwordHash = rehash;
                user.passwordScheme = SCHEME;
            }
            boolean trusted = user.totpEnabled && devices.use(user.id, deviceToken);
            SessionService.Issued issued = sessions.create(user, !user.totpEnabled || trusted, !trusted, ipHash,
                    client.userAgent());
            SessionState state = SessionState.of(issued.session(), user);
            if (state != SessionState.PENDING_MFA) {
                user.lastLoginAt = now();
                events.record(Type.LOGIN_SUCCESS, user.id, ipHash,
                        trusted ? Map.of("second_factor", false, "trusted_device", true)
                                : Map.of("second_factor", false));
            }
            return new AuthResult.Ok(issued, state);
        });
    }

    // --- Second factor -----------------------------------------------------------------------

    /**
     * Step 2: TOTP code or recovery code. The session gets a new ID (SPEC §13.3). With
     * {@code trustDevice} (and the option switched on) the browser also gets a trusted device token
     * ({@link AuthResult.Ok#device()}), replacing {@code previousDeviceToken}.
     */
    public AuthResult secondFactor(CurrentSession session, String code, boolean trustDevice,
            String previousDeviceToken, Client client) {
        String ipHash = ipHasher.hash(client.ip());
        if (session.state() != SessionState.PENDING_MFA) {
            return new AuthResult.Failed(CODE_FAILED);
        }
        if (throttle.blocked(Action.SECOND_FACTOR, ipHash)) {
            return codeFail(session.userId(), ipHash, client, "throttled", Type.MFA_FAILURE);
        }
        Optional<String> method = QuarkusTransaction.requiringNew().call(() -> {
            AppUser user = entityManager.find(AppUser.class, session.userId(), LockModeType.PESSIMISTIC_WRITE);
            if (user.lockedUntil != null && now().isBefore(user.lockedUntil)) {
                return Optional.of("locked");
            }
            return checkSecondFactor(user, code) ? Optional.<String>empty() : Optional.of("bad_code");
        });
        if (method.isPresent()) {
            throttle.record(Action.SECOND_FACTOR, ipHash);
            if (method.get().equals("bad_code")) {
                recordFailure(session.userId(), ipHash);
            }
            return codeFail(session.userId(), ipHash, client, method.get(), Type.MFA_FAILURE);
        }
        return QuarkusTransaction.requiringNew().call(() -> {
            AppUser user = entityManager.find(AppUser.class, session.userId());
            user.failedLogins = 0;
            user.lastLoginAt = now();
            SessionService.Issued issued = sessions.rotate(session.idHash(), true);
            events.record(Type.LOGIN_SUCCESS, user.id, ipHash, Map.of("second_factor", true));
            TrustedDevices.Issued device = null;
            if (trustDevice && devices.enabled()) {
                device = devices.trust(user.id, previousDeviceToken, client.userAgent());
                events.record(Type.DEVICE_TRUSTED, user.id, ipHash,
                        Map.of("days", devices.days()));
            }
            return new AuthResult.Ok(issued, SessionState.of(issued.session(), user), List.of(), device);
        });
    }

    /**
     * Checks a TOTP code (and remembers its step against replay) or consumes a recovery code.
     * Must run in a transaction holding a write lock on the user.
     */
    private boolean checkSecondFactor(AppUser user, String code) {
        if (!user.totpEnabled || code == null || code.length() > 64) {
            return false;
        }
        if (RecoveryCodes.looksLikeCode(code)) {
            int used = entityManager.createNativeQuery("UPDATE recovery_code SET used_at = ?1 "
                            + "WHERE user_id = ?2 AND code_hash = ?3 AND used_at IS NULL")
                    .setParameter(1, now())
                    .setParameter(2, user.id)
                    .setParameter(3, RecoveryCodes.hash(code))
                    .executeUpdate();
            if (used == 1) {
                events.record(Type.RECOVERY_CODE_USED, user.id, null, Map.of("remaining", remainingCodes(user.id)));
            }
            return used == 1;
        }
        OptionalLong step = totp.verify(totp.decrypt(user.totpSecret, user.id), code, user.totpLastStep);
        if (step.isPresent()) {
            user.totpLastStep = step.getAsLong();
            return true;
        }
        return false;
    }

    // --- 2FA setup ---------------------------------------------------------------------------

    /** Secret for the setup page; kept (encrypted) in the session until it is confirmed. */
    public TotpSetup startTotpSetup(CurrentSession session) {
        byte[] secret = sessions.pendingTotpSecret(session.idHash())
                .map(stored -> totp.decrypt(stored, session.userId()))
                .orElseGet(() -> {
                    byte[] fresh = totp.newSecret();
                    sessions.setPendingTotpSecret(session.idHash(), totp.encrypt(fresh, session.userId()));
                    return fresh;
                });
        String issuer = settings.site().title();
        return new TotpSetup(totp.display(secret), totp.uri(secret, issuer, session.username()));
    }

    /**
     * Confirms the setup with a first code: enables 2FA, creates ten recovery codes (returned
     * once) and gives the session a new ID.
     *
     * @param replace true to replace an existing secret (new phone); needs a fresh re-authentication
     */
    public AuthResult confirmTotpSetup(CurrentSession session, String code, Client client, boolean replace) {
        String ipHash = ipHasher.hash(client.ip());
        if (replace) {
            requireFreshReauth(session);
        } else if (session.totpEnabled()) {
            return new AuthResult.Failed(CODE_FAILED);
        }
        if (throttle.blocked(Action.SECOND_FACTOR, ipHash)) {
            return codeFail(session.userId(), ipHash, client, "throttled", Type.MFA_FAILURE);
        }
        Optional<byte[]> pending = sessions.pendingTotpSecret(session.idHash());
        if (pending.isEmpty()) {
            return new AuthResult.Failed(CODE_FAILED);
        }
        byte[] secret = totp.decrypt(pending.get(), session.userId());
        OptionalLong step = totp.verify(secret, code, null);
        if (step.isEmpty()) {
            throttle.record(Action.SECOND_FACTOR, ipHash);
            return codeFail(session.userId(), ipHash, client, "bad_code", Type.MFA_FAILURE);
        }
        return QuarkusTransaction.requiringNew().call(() -> {
            AppUser user = entityManager.find(AppUser.class, session.userId(), LockModeType.PESSIMISTIC_WRITE);
            user.totpSecret = totp.encrypt(secret, user.id);
            user.totpKeyVersion = KeyRing.TOTP_KEY_VERSION;
            user.totpEnabled = true;
            user.totpLastStep = step.getAsLong();
            if (replace) {
                // Trust was given with the old second factor (SPEC §13.2).
                devices.revokeAll(user.id, null);
            }
            List<String> codes = replaceRecoveryCodes(user.id);
            sessions.setPendingTotpSecret(session.idHash(), null);
            SessionService.Issued issued = sessions.rotate(session.idHash(), true);
            events.record(Type.MFA_ENABLED, user.id, ipHash);
            return new AuthResult.Ok(issued, SessionState.of(issued.session(), user), codes);
        });
    }

    /** New recovery codes; the old ones stop working. Requires a fresh re-authentication. */
    public List<String> regenerateRecoveryCodes(CurrentSession session, Client client) {
        requireFreshReauth(session);
        List<String> codes = QuarkusTransaction.requiringNew().call(() -> replaceRecoveryCodes(session.userId()));
        events.record(Type.RECOVERY_CODES_REGENERATED, session.userId(), ipHasher.hash(client.ip()));
        return codes;
    }

    /** Members may switch 2FA off again (SPEC §13.2); for all other roles it is mandatory. */
    public boolean disableTotp(CurrentSession session, Client client) {
        requireFreshReauth(session);
        if (session.role().isStaff()) {
            return false;
        }
        QuarkusTransaction.requiringNew().run(() -> {
            AppUser user = entityManager.find(AppUser.class, session.userId(), LockModeType.PESSIMISTIC_WRITE);
            user.totpEnabled = false;
            user.totpSecret = null;
            user.totpKeyVersion = null;
            user.totpLastStep = null;
            entityManager.createNativeQuery("DELETE FROM recovery_code WHERE user_id = ?1")
                    .setParameter(1, user.id)
                    .executeUpdate();
            devices.revokeAll(user.id, null);
        });
        events.record(Type.MFA_DISABLED, session.userId(), ipHasher.hash(client.ip()));
        return true;
    }

    public long remainingCodes(long userId) {
        return ((Number) entityManager.createNativeQuery(
                        "SELECT count(*) FROM recovery_code WHERE user_id = ?1 AND used_at IS NULL")
                .setParameter(1, userId)
                .getSingleResult()).longValue();
    }

    private List<String> replaceRecoveryCodes(long userId) {
        entityManager.createNativeQuery("DELETE FROM recovery_code WHERE user_id = ?1")
                .setParameter(1, userId)
                .executeUpdate();
        List<String> codes = RecoveryCodes.generate();
        for (String code : codes) {
            entityManager.createNativeQuery("INSERT INTO recovery_code (user_id, code_hash) VALUES (?1, ?2)")
                    .setParameter(1, userId)
                    .setParameter(2, RecoveryCodes.hash(code))
                    .executeUpdate();
        }
        return codes;
    }

    // --- Passwords and re-authentication -----------------------------------------------------

    /**
     * Sets a new password: the mandatory change after login, or a change on the account page
     * (which requires a fresh re-authentication). All other sessions of the user end.
     *
     * @return the violated rule, if any
     */
    public Optional<String> changePassword(CurrentSession session, String password, String repeat, Client client) {
        if (session.state() != SessionState.PENDING_PASSWORD_CHANGE) {
            requireFreshReauth(session);
        }
        Optional<String> invalid = validateNewPassword(session.userId(), password, repeat);
        if (invalid.isPresent()) {
            return invalid;
        }
        String hash = hasher.hash(password);
        QuarkusTransaction.requiringNew().run(() -> {
            AppUser user = entityManager.find(AppUser.class, session.userId(), LockModeType.PESSIMISTIC_WRITE);
            user.passwordHash = hash;
            user.passwordScheme = SCHEME;
            user.mustChangePassword = false;
            sessions.revokeAll(user.id, session.idHash());
            devices.revokeAll(user.id, null);
        });
        events.record(Type.PASSWORD_CHANGED, session.userId(), ipHasher.hash(client.ip()));
        return Optional.empty();
    }

    /**
     * Policy check for a new password of an existing user: rules of {@link PasswordPolicy}, both
     * entries equal, and not the current password.
     */
    public Optional<String> validateNewPassword(long userId, String password, String repeat) {
        if (password == null || !password.equals(repeat)) {
            return Optional.of("Die beiden Passwörter stimmen nicht überein.");
        }
        record Account(String username, String email, String hash) {
        }
        Account account = QuarkusTransaction.requiringNew().call(() -> {
            AppUser user = entityManager.find(AppUser.class, userId);
            return new Account(user.username, user.email, user.passwordHash);
        });
        Optional<PasswordPolicy.Violation> violation = PasswordPolicy.check(password, account.username,
                account.email, settings.site().title(), "nexura");
        if (violation.isPresent()) {
            return Optional.of(violation.get().message());
        }
        if (account.hash != null && hasher.verify(password, account.hash)) {
            return Optional.of("Das neue Passwort muss sich vom bisherigen unterscheiden.");
        }
        return Optional.empty();
    }

    /**
     * Fresh confirmation before sensitive actions (SPEC §13.3): password, and the TOTP code if
     * 2FA is enabled. Failures count towards the account lock like failed logins.
     */
    public boolean reauthenticate(CurrentSession session, String password, String code, Client client) {
        String ipHash = ipHasher.hash(client.ip());
        if (throttle.blocked(Action.LOGIN, ipHash) || password == null || password.length() > MAX_INPUT) {
            events.record(Type.REAUTH_FAILURE, session.userId(), ipHash, Map.of("reason", "throttled"));
            return false;
        }
        Candidate c = QuarkusTransaction.requiringNew().call(() -> {
            AppUser user = entityManager.find(AppUser.class, session.userId());
            return new Candidate(user.id, user.passwordHash, user.passwordScheme, user.lockedUntil);
        });
        boolean locked = c.lockedUntil != null && now().isBefore(c.lockedUntil);
        boolean valid = !locked && c.passwordHash != null && hasher.verify(password, c.passwordHash, c.scheme);
        if (valid && session.totpEnabled()) {
            valid = QuarkusTransaction.requiringNew().call(() -> checkSecondFactor(
                    entityManager.find(AppUser.class, session.userId(), LockModeType.PESSIMISTIC_WRITE), code));
        }
        if (!valid) {
            throttle.record(Action.LOGIN, ipHash);
            if (!locked) {
                recordFailure(session.userId(), ipHash);
            }
            FAILURES.warnf("login failed ip=%s reason=reauth", safe(client.ip()));
            events.record(Type.REAUTH_FAILURE, session.userId(), ipHash);
            return false;
        }
        sessions.confirmReauth(session.idHash());
        events.record(Type.REAUTH_SUCCESS, session.userId(), ipHash);
        return true;
    }

    /** The state of the session after a change (e.g. password changed, next: 2FA setup). */
    public SessionState stateOf(CurrentSession session) {
        return QuarkusTransaction.requiringNew().call(() -> {
            UserSession stored = entityManager.find(UserSession.class, session.idHash());
            AppUser user = entityManager.find(AppUser.class, session.userId());
            return stored == null || user == null ? SessionState.PENDING_MFA : SessionState.of(stored, user);
        });
    }

    public void requireFreshReauth(CurrentSession session) {
        if (!sessions.reauthFresh(session)) {
            throw new ReauthRequiredException();
        }
    }

    public void logout(CurrentSession session, Client client) {
        sessions.revoke(session.userId(), session.idHash());
        events.record(Type.LOGOUT, session.userId(), ipHasher.hash(client.ip()));
    }

    // --- Failures ----------------------------------------------------------------------------

    /** Counts a failed password or code and locks the account with growing waiting times. */
    private void recordFailure(long userId, String ipHash) {
        boolean locked = QuarkusTransaction.requiringNew().call(() -> {
            AppUser user = entityManager.find(AppUser.class, userId, LockModeType.PESSIMISTIC_WRITE);
            user.failedLogins++;
            Duration lock = throttle.lockFor(user.failedLogins);
            if (lock.isZero()) {
                return false;
            }
            user.lockedUntil = now().plus(lock);
            return true;
        });
        if (locked) {
            events.record(Type.ACCOUNT_LOCKED, userId, ipHash);
        }
    }

    private AuthResult fail(Long userId, String ipHash, Client client, String reason) {
        FAILURES.warnf("login failed ip=%s reason=%s", safe(client.ip()), reason);
        events.record(Type.LOGIN_FAILURE, userId, ipHash, Map.of("reason", reason));
        return new AuthResult.Failed(LOGIN_FAILED);
    }

    private AuthResult codeFail(Long userId, String ipHash, Client client, String reason, Type type) {
        FAILURES.warnf("login failed ip=%s reason=%s", safe(client.ip()), reason.equals("bad_code") ? "bad_2fa" : reason);
        events.record(type, userId, ipHash, Map.of("reason", reason));
        return new AuthResult.Failed(CODE_FAILED);
    }

    /** The IP comes from ClientAddress (an IP literal); anything else is masked against log injection. */
    private static String safe(String ip) {
        return ip != null && ip.matches("[0-9a-fA-F:.]{1,45}") ? ip : "unknown";
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(clock);
    }

    /** Data for the 2FA setup page. */
    public record TotpSetup(String secret, String uri) {
    }
}

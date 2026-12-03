package de.mwmrs.nexura.core.auth;

import de.mwmrs.nexura.core.auth.LoginThrottle.Action;
import de.mwmrs.nexura.core.auth.OneTimeTokens.Purpose;
import de.mwmrs.nexura.core.auth.SecurityEvents.Type;
import de.mwmrs.nexura.core.user.AppUser;
import de.mwmrs.nexura.core.user.UserRepository;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Duration;
import java.util.Optional;

/**
 * Password reset by e-mail (SPEC §13.1): one-time token valid for 30 minutes, the answer never
 * tells whether an address exists, and afterwards all sessions of the user end.
 */
@ApplicationScoped
public class PasswordResetService {

    public static final Duration VALIDITY = Duration.ofMinutes(30);
    /** At most one e-mail per account in this time, against mail bombing. */
    static final Duration RESEND_PAUSE = Duration.ofMinutes(2);

    private final EntityManager entityManager;
    private final UserRepository users;
    private final OneTimeTokens tokens;
    private final AuthMails mails;
    private final AuthService auth;
    private final PasswordHasher hasher;
    private final SessionService sessions;
    private final TrustedDevices devices;
    private final LoginThrottle throttle;
    private final IpHasher ipHasher;
    private final SecurityEvents events;

    PasswordResetService(EntityManager entityManager, UserRepository users, OneTimeTokens tokens, AuthMails mails,
            AuthService auth, PasswordHasher hasher, SessionService sessions, TrustedDevices devices,
            LoginThrottle throttle, IpHasher ipHasher, SecurityEvents events) {
        this.entityManager = entityManager;
        this.users = users;
        this.tokens = tokens;
        this.mails = mails;
        this.auth = auth;
        this.hasher = hasher;
        this.sessions = sessions;
        this.devices = devices;
        this.throttle = throttle;
        this.ipHasher = ipHasher;
        this.events = events;
    }

    /** Sends a reset link if an active account has this address. Always behaves the same outside. */
    public void request(String email, Client client) {
        String ipHash = ipHasher.hash(client.ip());
        if (email == null || email.isBlank() || email.length() > 254 || throttle.blocked(Action.RESET_REQUEST, ipHash)) {
            return;
        }
        throttle.record(Action.RESET_REQUEST, ipHash);
        record Recipient(long id, String email, String displayName) {
        }
        Optional<Recipient> recipient = QuarkusTransaction.requiringNew().call(() -> users.findByEmail(email.strip())
                .filter(u -> u.active)
                .map(u -> new Recipient(u.id, u.email, u.displayName)));
        if (recipient.isEmpty() || tokens.openSince(recipient.get().id(), Purpose.PASSWORD_RESET, RESEND_PAUSE)) {
            return;
        }
        String token = tokens.issue(recipient.get().id(), Purpose.PASSWORD_RESET, VALIDITY);
        mails.passwordReset(recipient.get().email(), recipient.get().displayName(), token);
        events.record(Type.PASSWORD_RESET_REQUESTED, recipient.get().id(), ipHash);
    }

    /** True if the token can still be used (to show the form). Invalid tokens count for throttling. */
    public boolean valid(String token, Client client) {
        String ipHash = ipHasher.hash(client.ip());
        if (throttle.blocked(Action.TOKEN, ipHash)) {
            return false;
        }
        boolean valid = tokens.peek(token, Purpose.PASSWORD_RESET).isPresent();
        if (!valid) {
            throttle.record(Action.TOKEN, ipHash);
        }
        return valid;
    }

    /**
     * Sets the new password with the token. Ends all sessions, lifts a temporary lock and clears a
     * pending password change.
     *
     * @return the violated rule, or {@link #INVALID} if the token cannot be used
     */
    public Optional<String> complete(String token, String password, String repeat, Client client) {
        Optional<Long> userId = tokens.peek(token, Purpose.PASSWORD_RESET);
        if (userId.isEmpty()) {
            return Optional.of(INVALID);
        }
        Optional<String> invalid = auth.validateNewPassword(userId.get(), password, repeat);
        if (invalid.isPresent()) {
            return invalid;
        }
        String hash = hasher.hash(password);
        boolean done = QuarkusTransaction.requiringNew().call(() -> {
            Optional<Long> consumed = tokens.consume(token, Purpose.PASSWORD_RESET);
            if (consumed.isEmpty()) {
                return false;
            }
            AppUser user = entityManager.find(AppUser.class, consumed.get(), LockModeType.PESSIMISTIC_WRITE);
            user.passwordHash = hash;
            user.passwordScheme = AuthService.SCHEME;
            user.mustChangePassword = false;
            user.failedLogins = 0;
            user.lockedUntil = null;
            sessions.revokeAll(user.id, null);
            devices.revokeAll(user.id, null);
            return true;
        });
        if (!done) {
            return Optional.of(INVALID);
        }
        events.record(Type.PASSWORD_RESET_COMPLETED, userId.get(), ipHasher.hash(client.ip()));
        return Optional.empty();
    }

    /** Marker result of {@link #complete}: the link is expired or used. */
    public static final String INVALID = "invalid";
}

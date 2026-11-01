package de.mwmrs.nexura.core.auth;

import de.mwmrs.nexura.core.auth.LoginThrottle.Action;
import de.mwmrs.nexura.core.auth.OneTimeTokens.EmailChange;
import de.mwmrs.nexura.core.auth.OneTimeTokens.Purpose;
import de.mwmrs.nexura.core.auth.SecurityEvents.Type;
import de.mwmrs.nexura.core.user.AppUser;
import de.mwmrs.nexura.core.user.EmailAddresses;
import de.mwmrs.nexura.core.user.UserRepository;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;

/**
 * Changing the own e-mail address on the account page (SPEC §13.3). The request needs a fresh
 * re-authentication; the new address applies only once the link sent to it is confirmed, and the
 * previous address is told about the change. Whether another account already uses an address is
 * never shown: such a request looks the same, but no mail is sent.
 */
@ApplicationScoped
public class EmailChangeService {

    public static final Duration VALIDITY = Duration.ofHours(24);
    /** At most one e-mail per account in this time, so that the form cannot flood a third party. */
    static final Duration RESEND_PAUSE = Duration.ofMinutes(2);

    public enum Result {
        CHANGED, INVALID, TAKEN
    }

    private final EntityManager entityManager;
    private final UserRepository users;
    private final OneTimeTokens tokens;
    private final AuthMails mails;
    private final AuthService auth;
    private final LoginThrottle throttle;
    private final IpHasher ipHasher;
    private final SecurityEvents events;

    EmailChangeService(EntityManager entityManager, UserRepository users, OneTimeTokens tokens, AuthMails mails,
            AuthService auth, LoginThrottle throttle, IpHasher ipHasher, SecurityEvents events) {
        this.entityManager = entityManager;
        this.users = users;
        this.tokens = tokens;
        this.mails = mails;
        this.auth = auth;
        this.throttle = throttle;
        this.ipHasher = ipHasher;
        this.events = events;
    }

    /**
     * Sends a confirmation link to the new address. A token is issued even if the address is taken
     * (but not mailed), so that the pause between requests does not tell either.
     *
     * @return the message for the user if the input is not acceptable
     */
    public Optional<String> request(CurrentSession session, String newEmail, Client client) {
        auth.requireFreshReauth(session);
        String email = newEmail == null ? "" : newEmail.strip();
        if (!EmailAddresses.plausible(email)) {
            return Optional.of("Bitte gib eine gültige E-Mail-Adresse ein.");
        }
        record Account(String email, String displayName, boolean taken) {
        }
        Account account = QuarkusTransaction.requiringNew().call(() -> {
            AppUser user = entityManager.find(AppUser.class, session.userId());
            return new Account(user.email, user.displayName, users.findByEmail(email)
                    .filter(other -> !other.id.equals(user.id)).isPresent());
        });
        if (email.equalsIgnoreCase(account.email())) {
            return Optional.of("Das ist bereits die Adresse deines Kontos.");
        }
        if (tokens.openSince(session.userId(), Purpose.EMAIL_CHANGE, RESEND_PAUSE)) {
            return Optional.of("Eben wurde schon ein Link verschickt. Bitte versuche es in zwei Minuten noch einmal.");
        }
        String token = tokens.issueEmailChange(session.userId(), email, VALIDITY);
        if (!account.taken()) {
            mails.emailChange(email, account.displayName(), token);
        }
        events.record(Type.EMAIL_CHANGE_REQUESTED, session.userId(), ipHasher.hash(client.ip()));
        return Optional.empty();
    }

    /** True if the link can still be used (to show the form). Invalid tokens count for throttling. */
    public boolean valid(String token, Client client) {
        String ipHash = ipHasher.hash(client.ip());
        if (throttle.blocked(Action.TOKEN, ipHash)) {
            return false;
        }
        boolean valid = tokens.peek(token, Purpose.EMAIL_CHANGE).isPresent();
        if (!valid) {
            throttle.record(Action.TOKEN, ipHash);
        }
        return valid;
    }

    /**
     * Applies the new address with the token. Withdraws open invitation, reset and change links
     * (they went to the old address) and bumps the user's version, so that an open admin form does
     * not write the old address back.
     */
    public Result confirm(String token, Client client) {
        record Change(Result result, long userId, String previous, String displayName) {
        }
        Change change;
        try {
            change = QuarkusTransaction.requiringNew().call(() -> {
                // The user row first, then the token: the same order as UserManager, which locks
                // the user and then withdraws their tokens.
                Optional<Long> owner = tokens.peek(token, Purpose.EMAIL_CHANGE);
                if (owner.isEmpty()) {
                    return new Change(Result.INVALID, 0, null, null);
                }
                AppUser user = entityManager.find(AppUser.class, owner.get(), LockModeType.PESSIMISTIC_WRITE);
                Optional<EmailChange> consumed = tokens.consumeEmailChange(token)
                        .filter(c -> c.userId() == user.id);
                if (consumed.isEmpty() || !user.active) {
                    return new Change(Result.INVALID, user.id, null, null);
                }
                String email = consumed.get().newEmail();
                if (users.findByEmail(email).filter(other -> !other.id.equals(user.id)).isPresent()) {
                    return new Change(Result.TAKEN, user.id, null, null);
                }
                Change done = new Change(Result.CHANGED, user.id, user.email, user.displayName);
                user.email = email;
                user.version++;
                entityManager.flush();
                for (Purpose purpose : List.of(Purpose.INVITE, Purpose.PASSWORD_RESET, Purpose.EMAIL_CHANGE)) {
                    tokens.revoke(user.id, purpose);
                }
                return done;
            });
        } catch (RuntimeException e) {
            if (!uniqueViolation(e)) {
                throw e;
            }
            // Another account took the address at the same moment (unique index).
            return Result.TAKEN;
        }
        if (change.result() == Result.CHANGED) {
            events.record(Type.EMAIL_CHANGED, change.userId(), ipHasher.hash(client.ip()));
            mails.emailChanged(change.previous(), change.displayName());
        }
        return change.result();
    }

    /** True if a unique index refused the change (SQLState 23505), however JPA or JTA wrapped it. */
    private static boolean uniqueViolation(Throwable e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation && "23505".equals(violation.getSQLState())) {
                return true;
            }
        }
        return false;
    }
}

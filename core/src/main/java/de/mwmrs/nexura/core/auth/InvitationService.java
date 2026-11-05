package de.mwmrs.nexura.core.auth;

import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.auth.OneTimeTokens.Purpose;
import de.mwmrs.nexura.core.auth.SecurityEvents.Type;
import de.mwmrs.nexura.core.plugin.PluginEvents;
import de.mwmrs.nexura.core.user.AppUser;
import de.mwmrs.nexura.core.user.UserRepository;
import de.mwmrs.nexura.plugin.event.UserCreated;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.text.Normalizer;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.jboss.logging.Logger;

/**
 * Invitations (SPEC §13.1): there is no self-registration. An admin (in M2 only the bootstrap at
 * the first start; the API follows in M3) creates an account without password and sends a link,
 * valid for 48 hours, to choose one.
 */
@ApplicationScoped
public class InvitationService {

    public static final Duration VALIDITY = Duration.ofHours(48);
    private static final Logger LOG = Logger.getLogger(InvitationService.class);

    private final EntityManager entityManager;
    private final UserRepository users;
    private final OneTimeTokens tokens;
    private final AuthMails mails;
    private final AuthService auth;
    private final PasswordHasher hasher;
    private final LoginThrottle throttle;
    private final IpHasher ipHasher;
    private final SecurityEvents events;
    private final PluginEvents pluginEvents;

    InvitationService(EntityManager entityManager, UserRepository users, OneTimeTokens tokens, AuthMails mails,
            AuthService auth, PasswordHasher hasher, LoginThrottle throttle, IpHasher ipHasher, SecurityEvents events,
            PluginEvents pluginEvents) {
        this.pluginEvents = pluginEvents;
        this.entityManager = entityManager;
        this.users = users;
        this.tokens = tokens;
        this.mails = mails;
        this.auth = auth;
        this.hasher = hasher;
        this.throttle = throttle;
        this.ipHasher = ipHasher;
        this.events = events;
    }

    /** Creates an account without password and sends the invitation. Returns the user ID. */
    public long invite(String email, String displayName, Role role, Long invitedBy) {
        return invite(email, displayName, role, invitedBy, false);
    }

    private long invite(String email, String displayName, Role role, Long invitedBy, boolean blocking) {
        record Invitee(long id, String username) {
        }
        Invitee invitee = QuarkusTransaction.requiringNew().call(() -> {
            AppUser user = new AppUser();
            user.email = email.strip();
            user.username = uniqueUsername(email);
            user.displayName = displayName == null || displayName.isBlank() ? user.username : displayName.strip();
            user.slug = uniqueSlug(user.username);
            user.role = role;
            entityManager.persist(user);
            entityManager.flush();
            pluginEvents.fire(new UserCreated(user.id, user.role.name().toLowerCase(Locale.ROOT)));
            return new Invitee(user.id, user.username);
        });
        send(invitee.id(), invitedBy, blocking);
        return invitee.id();
    }

    /** Sends a new invitation to an account that has no password yet; the old link stops working. */
    public void send(long userId, Long invitedBy) {
        send(userId, invitedBy, false);
    }

    /**
     * @param blocking send synchronously; if that fails, the token is withdrawn and the exception
     *                 propagates, so that a retry is possible at once
     */
    private void send(long userId, Long invitedBy, boolean blocking) {
        AppUser user = QuarkusTransaction.requiringNew().call(() -> {
            AppUser found = entityManager.find(AppUser.class, userId);
            entityManager.detach(found);
            return found;
        });
        if (user.passwordHash != null) {
            throw new IllegalStateException("the account already has a password");
        }
        String token = tokens.issue(user.id, Purpose.INVITE, VALIDITY);
        try {
            mails.invitation(user.email, user.displayName, user.username, token, blocking);
        } catch (RuntimeException e) {
            tokens.revoke(user.id, Purpose.INVITE);
            throw e;
        }
        events.record(Type.INVITE_SENT, user.id, null, invitedBy == null ? Map.of() : Map.of("by", invitedBy));
    }

    /**
     * First start (SPEC §13.1, {@code nexura.bootstrap.admin-email}): if no admin can sign in yet,
     * an admin account for the address is created and invited. Idempotent: nothing happens if an
     * admin with password exists or the invitation is still open, so restarts send no mail. The
     * mail is sent synchronously; if it fails, the next start tries again.
     */
    public void bootstrapAdmin(String email) {
        try {
            bootstrap(email);
        } catch (RuntimeException e) {
            LOG.errorf("Bootstrap: the invitation of the first admin could not be sent (%s); "
                    + "check the SMTP settings, the next start tries again", e.getMessage());
        }
    }

    private void bootstrap(String email) {
        boolean adminExists = QuarkusTransaction.requiringNew().call(() -> users
                .count("role = ?1 and active = true and passwordHash is not null", Role.ADMIN) > 0);
        if (adminExists) {
            return;
        }
        Optional<AppUser> existing = QuarkusTransaction.requiringNew().call(() -> users.findByEmail(email.strip())
                .map(u -> {
                    entityManager.detach(u);
                    return u;
                }));
        if (existing.isEmpty()) {
            long id = invite(email, null, Role.ADMIN, null, true);
            events.record(Type.BOOTSTRAP_ADMIN, id, null);
            LOG.infof("Bootstrap: invited the first admin (user %d); the link is valid for 48 hours", id);
            return;
        }
        AppUser user = existing.get();
        if (user.role != Role.ADMIN || user.passwordHash != null || !user.active) {
            LOG.warnf("Bootstrap: the account of nexura.bootstrap.admin-email is no admin without password; nothing done");
            return;
        }
        if (tokens.openSince(user.id, Purpose.INVITE, VALIDITY)) {
            return;
        }
        send(user.id, null, true);
        events.record(Type.BOOTSTRAP_ADMIN, user.id, null, Map.of("resent", true));
        LOG.infof("Bootstrap: sent a new invitation to the first admin (user %d)", user.id);
    }

    /** The display name for the greeting, if the token is valid. Invalid tokens count for throttling. */
    public Optional<String> invitee(String token, Client client) {
        String ipHash = ipHasher.hash(client.ip());
        if (throttle.blocked(LoginThrottle.Action.TOKEN, ipHash)) {
            return Optional.empty();
        }
        Optional<String> name = tokens.peek(token, Purpose.INVITE)
                .map(id -> QuarkusTransaction.requiringNew().call(() -> entityManager.find(AppUser.class, id).displayName));
        if (name.isEmpty()) {
            throttle.record(LoginThrottle.Action.TOKEN, ipHash);
        }
        return name;
    }

    /**
     * Sets the first password with the invitation token.
     *
     * @return the violated rule, or {@link PasswordResetService#INVALID} if the link cannot be used
     */
    public Optional<String> accept(String token, String password, String repeat, Client client) {
        Optional<Long> userId = tokens.peek(token, Purpose.INVITE);
        if (userId.isEmpty()) {
            return Optional.of(PasswordResetService.INVALID);
        }
        Optional<String> invalid = auth.validateNewPassword(userId.get(), password, repeat);
        if (invalid.isPresent()) {
            return invalid;
        }
        String hash = hasher.hash(password);
        boolean done = QuarkusTransaction.requiringNew().call(() -> {
            Optional<Long> consumed = tokens.consume(token, Purpose.INVITE);
            if (consumed.isEmpty()) {
                return false;
            }
            AppUser user = entityManager.find(AppUser.class, consumed.get(), LockModeType.PESSIMISTIC_WRITE);
            if (user.passwordHash != null) {
                return false;
            }
            user.passwordHash = hash;
            user.passwordScheme = AuthService.SCHEME;
            return true;
        });
        if (!done) {
            return Optional.of(PasswordResetService.INVALID);
        }
        events.record(Type.INVITE_ACCEPTED, userId.get(), ipHasher.hash(client.ip()));
        return Optional.empty();
    }

    private String uniqueUsername(String email) {
        String base = email.strip().split("@")[0].toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]", "");
        String candidate = base.isEmpty() ? "user" : base;
        for (int i = 2; users.count("lower(username) = ?1", candidate) > 0; i++) {
            candidate = base + i;
        }
        return candidate;
    }

    private String uniqueSlug(String username) {
        String base = slugify(username);
        String candidate = base.isEmpty() ? "user" : base;
        for (int i = 2; users.count("slug", candidate) > 0; i++) {
            candidate = base + "-" + i;
        }
        return candidate;
    }

    static String slugify(String value) {
        String ascii = Normalizer.normalize(value.toLowerCase(Locale.ROOT)
                        .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss"),
                Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return ascii.replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
    }
}

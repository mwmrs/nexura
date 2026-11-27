package de.mwmrs.nexura.core.auth;

import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.setting.SettingsService;
import de.mwmrs.nexura.core.setting.SiteSettings;
import de.mwmrs.nexura.core.user.AppUser;
import de.mwmrs.nexura.core.view.AccountView;
import de.mwmrs.nexura.core.view.SessionView;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Map;

/** The account page (SPEC §8.1 {@code /account}): own data, 2FA status and active sessions. */
@ApplicationScoped
public class AccountService {

    private static final Map<Role, String> ROLE_LABELS = Map.of(Role.ADMIN, "Administration", Role.EDITOR,
            "Redaktion", Role.AUTHOR, "Autor/in", Role.CONTRIBUTOR, "Mitarbeit", Role.MEMBER, "Mitglied");

    private final EntityManager entityManager;
    private final SessionService sessions;
    private final AuthService auth;
    private final SettingsService settings;
    private final IpHasher ipHasher;
    private final SecurityEvents events;

    AccountService(EntityManager entityManager, SessionService sessions, AuthService auth, SettingsService settings,
            IpHasher ipHasher, SecurityEvents events) {
        this.entityManager = entityManager;
        this.sessions = sessions;
        this.auth = auth;
        this.settings = settings;
        this.ipHasher = ipHasher;
        this.events = events;
    }

    public record Overview(AccountView account, List<SessionView> sessions) {
    }

    @Transactional
    public Overview overview(CurrentSession session) {
        AppUser user = entityManager.find(AppUser.class, session.userId());
        SiteSettings site = settings.site();
        DateTimeFormatter format = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
                .withLocale(site.locale())
                .withZone(site.timezone());
        AccountView account = new AccountView(user.displayName, user.username, user.email, ROLE_LABELS.get(user.role),
                user.totpEnabled, user.role.isStaff(), auth.remainingCodes(user.id), sessions.reauthFresh(session));
        List<SessionView> list = sessions.list(user.id).stream()
                .map(s -> new SessionView(s.idHash, s.idHash.equals(session.idHash()), device(s.userAgent),
                        format(format, s.createdAt), format(format, s.lastSeenAt)))
                .toList();
        return new Overview(account, list);
    }

    /** Ends one of the user's own sessions; needs a fresh re-authentication (ASVS V7.5.2). */
    public boolean revokeSession(CurrentSession session, String idHash, Client client) {
        auth.requireFreshReauth(session);
        boolean revoked = idHash != null && idHash.matches("[0-9a-f]{64}") && sessions.revoke(session.userId(), idHash);
        if (revoked) {
            events.record(SecurityEvents.Type.SESSION_REVOKED, session.userId(), ipHasher.hash(client.ip()));
        }
        return revoked;
    }

    /** Ends all other sessions of the user ("sign out everywhere"); needs a fresh re-authentication. */
    public int revokeOtherSessions(CurrentSession session, Client client) {
        auth.requireFreshReauth(session);
        int count = sessions.revokeAll(session.userId(), session.idHash());
        events.record(SecurityEvents.Type.SESSIONS_REVOKED, session.userId(), ipHasher.hash(client.ip()),
                Map.of("count", count));
        return count;
    }

    /** A short, readable device description from the user agent (no fingerprinting). */
    static String device(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) {
            return "Unbekanntes Gerät";
        }
        String browser = userAgent.contains("Edg/") ? "Edge" : userAgent.contains("Firefox/") ? "Firefox"
                : userAgent.contains("Chrome/") ? "Chrome" : userAgent.contains("Safari/") ? "Safari" : null;
        String os = userAgent.contains("Android") ? "Android" : userAgent.contains("iPhone") || userAgent.contains("iPad")
                ? "iOS" : userAgent.contains("Windows") ? "Windows" : userAgent.contains("Mac OS") ? "macOS"
                : userAgent.contains("Linux") ? "Linux" : null;
        if (browser == null && os == null) {
            return userAgent.length() > 40 ? userAgent.substring(0, 40) + "…" : userAgent;
        }
        return browser == null ? os : os == null ? browser : browser + " auf " + os;
    }

    private static String format(DateTimeFormatter format, OffsetDateTime at) {
        return at == null ? null : format.format(at);
    }
}

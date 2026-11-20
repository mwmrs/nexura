package de.mwmrs.nexura.core.importing;

import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.auth.PasswordHasher;
import de.mwmrs.nexura.core.auth.SecurityEvents.Type;
import de.mwmrs.nexura.core.cache.SiteChanged;
import de.mwmrs.nexura.core.config.NexuraConfig;
import de.mwmrs.nexura.core.editing.Slugs;
import de.mwmrs.nexura.core.user.AppUser;
import de.mwmrs.nexura.core.user.EmailAddresses;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Creates, links and updates imported user accounts (SPEC §16.2, step 1). Must run in a
 * transaction; the caller records {@code USER_IMPORTED} after it has committed.
 *
 * <ul>
 * <li>An account with the same username or e-mail (case-insensitive) that existed before is
 * <em>linked</em>: mapped, never changed. If username and e-mail belong to two different
 * accounts, the user is skipped.</li>
 * <li>A second run updates display name, e-mail, role and password hash only while the account
 * is <em>untouched</em>: created by the import, never logged in, password still from the source,
 * and not changed in Nexura (no such event in the audit log). {@code must_change_password} is set
 * on creation and when an untouched account is promoted to a staff role.</li>
 * <li>A user without a known role becomes an inactive {@code member}.</li>
 * </ul>
 */
@ApplicationScoped
public class ImportedUsers {

    public static final String TYPE = "user";
    static final int MAX_DISPLAY_NAME = 100;
    private static final List<Type> NEXURA_CHANGES = List.of(Type.LOGIN_SUCCESS, Type.USER_UPDATED,
            Type.ROLE_CHANGED, Type.USER_ACTIVATED, Type.USER_DEACTIVATED, Type.USER_UNLOCKED, Type.MFA_RESET,
            Type.MFA_ENABLED, Type.PASSWORD_CHANGED, Type.PASSWORD_RESET_COMPLETED, Type.EMAIL_CHANGED,
            Type.INVITE_ACCEPTED);
    private static final Pattern USERNAME = Pattern.compile("^[^\\p{Cntrl}]{1,60}$");

    private final EntityManager entityManager;
    private final ImportMappings mappings;
    private final boolean forcePasswordChange;
    private final Event<SiteChanged> siteChanged;

    ImportedUsers(EntityManager entityManager, ImportMappings mappings, NexuraConfig config,
            Event<SiteChanged> siteChanged) {
        this.entityManager = entityManager;
        this.mappings = mappings;
        this.forcePasswordChange = config.importing().forcePasswordChange();
        this.siteChanged = siteChanged;
    }

    public Result upsert(String system, ImportedUser source) {
        List<String> notes = new ArrayList<>();
        String username = source.username() == null ? "" : source.username().strip();
        String email = source.email() == null ? "" : source.email().strip();
        if (!USERNAME.matcher(username).matches()) {
            notes.add("ungültiger Benutzername");
            return Result.of(Outcome.SKIPPED, null, notes);
        }
        Optional<Mapping> mapping = mappings.find(system, TYPE, source.sourceId());
        Optional<AppUser> mapped = mapping.map(m -> entityManager.find(AppUser.class, m.targetId()));
        if (mapped.isPresent()) {
            if (mapping.get().linked()) {
                return Result.of(Outcome.LINKED, mapped.get().id, notes);
            }
            return update(mapped.get(), source, email, notes);
        }
        if (mapping.isPresent()) {
            notes.add("in Nexura gelöscht, neu angelegt");
        }

        Optional<AppUser> byName = findOne("lower(u.username) = lower(?1)", username);
        Optional<AppUser> byEmail = email.isEmpty() ? Optional.empty() : findOne("lower(u.email) = lower(?1)", email);
        if (byName.isPresent() && byEmail.isPresent() && !byName.get().id.equals(byEmail.get().id)) {
            notes.add("Benutzername und E-Mail-Adresse gehören zu zwei verschiedenen Nexura-Konten");
            return Result.of(Outcome.SKIPPED, null, notes);
        }
        Optional<AppUser> existing = byName.or(() -> byEmail);
        if (existing.isPresent()) {
            AppUser user = existing.get();
            notes.add("mit dem vorhandenen Konto " + (user.username.contains("@") ? "ID " + user.id : "„" + user.username + "“")
                    + " verknüpft ("
                    + (byName.isPresent() ? "gleicher Benutzername" : "gleiche E-Mail-Adresse") + ")");
            mappings.put(system, TYPE, source.sourceId(), user.id, true);
            return Result.of(Outcome.LINKED, user.id, notes);
        }
        if (!EmailAddresses.plausible(email)) {
            notes.add("ungültige oder fehlende E-Mail-Adresse");
            return Result.of(Outcome.SKIPPED, null, notes);
        }
        return create(system, source, username, email, notes);
    }

    private Result create(String system, ImportedUser source, String username, String email, List<String> notes) {
        AppUser user = new AppUser();
        user.username = username;
        user.email = email;
        user.displayName = displayName(source.displayName(), username, notes);
        user.slug = uniqueSlug(source.slugHint(), username, null);
        Role role = role(source, notes);
        user.role = role;
        user.active = source.role() != null;
        password(user, source.passwordHash(), notes);
        user.mustChangePassword = forcePasswordChange && role.isStaff();
        entityManager.persist(user);
        entityManager.flush();
        if (source.registeredAt() != null) {
            // created_at is not insertable through the entity (the database sets it).
            entityManager.createNativeQuery("UPDATE app_user SET created_at = ?1 WHERE id = ?2")
                    .setParameter(1, source.registeredAt()).setParameter(2, user.id).executeUpdate();
        }
        mappings.put(system, TYPE, source.sourceId(), user.id, false);
        siteChanged.fire(new SiteChanged("user imported"));
        return Result.of(Outcome.CREATED, user.id, notes);
    }

    private Result update(AppUser user, ImportedUser source, String email, List<String> notes) {
        Role role = role(source, new ArrayList<>());
        boolean untouched = user.lastLoginAt == null && !PasswordHasher.ARGON2ID.equals(user.passwordScheme)
                && !changedInNexura(user.id);
        String displayName = displayName(source.displayName(), user.username, new ArrayList<>());
        if (!untouched) {
            List<String> differences = new ArrayList<>();
            if (!displayName.equals(user.displayName)) {
                differences.add("Anzeigename");
            }
            if (!email.equalsIgnoreCase(user.email)) {
                differences.add("E-Mail-Adresse");
            }
            if (role != user.role || (source.role() != null) != user.active) {
                differences.add("Rolle");
            }
            if (!differences.isEmpty()) {
                notes.add("seit dem Import in Nexura verwendet, nicht aktualisiert (abweichend: "
                        + String.join(", ", differences) + ")");
            }
            return Result.of(Outcome.KEPT, user.id, notes);
        }

        boolean changed = false;
        if (!displayName.equals(user.displayName)) {
            user.displayName = displayName;
            changed = true;
        }
        if (!email.equalsIgnoreCase(user.email)) {
            if (!EmailAddresses.plausible(email)) {
                notes.add("ungültige E-Mail-Adresse, bisherige behalten");
            } else if (findOne("lower(u.email) = lower(?1)", email).filter(other -> !other.id.equals(user.id)).isPresent()) {
                notes.add("E-Mail-Adresse gehört einem anderen Konto, bisherige behalten");
            } else {
                user.email = email;
                changed = true;
            }
        }
        if (role != user.role || (source.role() != null) != user.active) {
            user.role = role;
            user.active = source.role() != null;
            // Promoted in the source: the old password must be replaced as for a new staff account.
            if (forcePasswordChange && role.isStaff()) {
                user.mustChangePassword = true;
            }
            changed = true;
        }
        String scheme = PasswordHasher.legacySchemeOf(source.passwordHash()).orElse(null);
        String hash = scheme == null ? null : source.passwordHash();
        if (!Objects.equals(hash, user.passwordHash)) {
            user.passwordHash = hash;
            user.passwordScheme = scheme;
            changed = true;
        }
        if (hash == null) {
            notes.add("kein verwendbares Passwort, Anmeldung erst nach „Passwort vergessen“");
        }
        if (!changed) {
            return Result.of(Outcome.UNCHANGED, user.id, notes);
        }
        // Like UserManager: an open admin form must not write back the old values.
        user.version++;
        siteChanged.fire(new SiteChanged("user import updated"));
        return Result.of(Outcome.UPDATED, user.id, notes);
    }

    /**
     * True if an admin or the user changed the account in Nexura (audit log), e.g. deactivated it
     * before its first login. Such accounts are not updated from the source any more.
     */
    private boolean changedInNexura(long userId) {
        return !entityManager.createNativeQuery("SELECT 1 FROM security_event WHERE user_id = ?1 AND type IN ("
                        + NEXURA_CHANGES.stream().map(t -> "'" + t.code() + "'").collect(Collectors.joining(", "))
                        + ") LIMIT 1")
                .setParameter(1, userId).getResultList().isEmpty();
    }

    private static Role role(ImportedUser source, List<String> notes) {
        if (source.role() == null) {
            notes.add("keine bekannte Rolle, als inaktives Mitglied angelegt");
            return Role.MEMBER;
        }
        return source.role();
    }

    private static void password(AppUser user, String hash, List<String> notes) {
        Optional<String> scheme = PasswordHasher.legacySchemeOf(hash);
        if (scheme.isEmpty()) {
            notes.add("kein verwendbares Passwort, Anmeldung erst nach „Passwort vergessen“");
            return;
        }
        user.passwordHash = hash;
        user.passwordScheme = scheme.get();
    }

    private static String displayName(String value, String username, List<String> notes) {
        String name = value == null || value.isBlank() ? username : value.strip();
        if (name.length() > MAX_DISPLAY_NAME) {
            notes.add("Anzeigename auf " + MAX_DISPLAY_NAME + " Zeichen gekürzt");
            name = name.substring(0, MAX_DISPLAY_NAME).strip();
        }
        return name;
    }

    private String uniqueSlug(String hint, String username, Long self) {
        String base = hint == null ? "" : Slugs.fromTitle(hint);
        if (base.isEmpty()) {
            base = Slugs.fromTitle(username);
        }
        if (base.isEmpty()) {
            base = "user";
        }
        base = base.length() > 60 ? base.substring(0, 60).replaceAll("-+$", "") : base;
        String candidate = base;
        for (int i = 2; slugTaken(candidate, self); i++) {
            candidate = base + "-" + i;
        }
        return candidate;
    }

    private boolean slugTaken(String slug, Long self) {
        return !entityManager.createQuery("select u.id from AppUser u where u.slug = ?1", Long.class)
                .setParameter(1, slug).getResultStream().filter(id -> !id.equals(self)).toList().isEmpty();
    }

    private Optional<AppUser> findOne(String condition, String value) {
        return entityManager.createQuery("from AppUser u where " + condition, AppUser.class)
                .setParameter(1, value.toLowerCase(Locale.ROOT)).setMaxResults(1).getResultStream().findFirst();
    }
}

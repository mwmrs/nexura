package de.mwmrs.nexura.importer.steps;

import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.auth.SecurityEvents;
import de.mwmrs.nexura.core.importing.ImportedUser;
import de.mwmrs.nexura.core.importing.ImportedUsers;
import de.mwmrs.nexura.core.importing.Outcome;
import de.mwmrs.nexura.core.importing.Result;
import de.mwmrs.nexura.importer.report.ImportReport;
import de.mwmrs.nexura.importer.report.Step;
import de.mwmrs.nexura.importer.wp.WpText;
import de.mwmrs.nexura.importer.wp.WpUser;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.Optional;

/** Step 1: users with their roles and password hashes (SPEC §16.2). */
@ApplicationScoped
public class UsersStep implements ImportStep {

    private static final DateTimeFormatter WP_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final ImportedUsers users;
    private final SecurityEvents events;

    UsersStep(ImportedUsers users, SecurityEvents events) {
        this.users = users;
        this.events = events;
    }

    @Override
    public Step step() {
        return Step.USERS;
    }

    @Override
    public void run(StepContext context) throws Exception {
        ImportReport.Section report = context.report();
        for (WpUser user : context.source().users()) {
            String label = label(user);
            Optional<Role> role = WpRoles.highest(user.roles());
            if (user.capabilities() != null && user.roles().isEmpty()) {
                report.remark("Rollen", label + ": Rollenangabe leer oder nicht lesbar");
            }
            user.roles().stream().filter(r -> !WpRoles.known(r)).forEach(r ->
                    report.remark("Rollen", label + ": unbekannte Rolle „" + r + "“ nicht übernommen"));
            Result result = users.upsert(SYSTEM, new ImportedUser(
                    Long.toString(user.id()),
                    user.login(),
                    user.email(),
                    WpText.decodeEntities(user.displayName()),
                    WpText.percentDecode(user.nicename()),
                    role.orElse(null),
                    user.passwordHash(),
                    registered(user.registered())));
            report.count(result.outcome());
            result.notes().forEach(note -> report.remark(category(result.outcome()), label + ": " + note));
            if (result.outcome() == Outcome.CREATED) {
                long id = result.targetId();
                context.afterCommit(() -> events.record(SecurityEvents.Type.USER_IMPORTED, id, null,
                        Map.of("source", SYSTEM, "sourceId", user.id(), "role", role.orElse(Role.MEMBER).code())));
            }
        }
    }

    /** WP ID and login; a login that looks like an e-mail address is left out of the report. */
    static String label(WpUser user) {
        String login = user.login() == null ? "" : user.login();
        return "WP-Benutzer " + user.id() + (login.isBlank() || login.contains("@") ? "" : " („" + login + "“)");
    }

    private static String category(Outcome outcome) {
        return switch (outcome) {
            case SKIPPED -> "Nicht importiert";
            case LINKED -> "Verknüpft";
            case KEPT -> "Nicht aktualisiert";
            default -> "Hinweise";
        };
    }

    static OffsetDateTime registered(String value) {
        if (value == null || value.startsWith("0000")) {
            return null;
        }
        try {
            return LocalDateTime.parse(value.length() > 19 ? value.substring(0, 19) : value, WP_TIME)
                    .atOffset(ZoneOffset.UTC);
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}

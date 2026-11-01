package de.mwmrs.nexura.core.auth;

import de.mwmrs.nexura.core.config.NexuraConfig;
import de.mwmrs.nexura.core.setting.SettingsService;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.Mailer;
import io.quarkus.mailer.reactive.ReactiveMailer;
import jakarta.enterprise.context.ApplicationScoped;
import org.jboss.logging.Logger;

/**
 * E-mails for invitations, password resets (SPEC §13.1) and e-mail changes (§13.3). Plain text
 * only: no HTML that could carry injected markup. Links are built from
 * {@code nexura.site.base-url}, never from the request's {@code Host} header. Sending is
 * asynchronous, so that the response time does not tell whether an account exists; only the
 * bootstrap invitation is sent synchronously, so that a failure is noticed.
 */
@ApplicationScoped
public class AuthMails {

    private static final Logger LOG = Logger.getLogger(AuthMails.class);

    private final ReactiveMailer mailer;
    private final Mailer blockingMailer;
    private final SettingsService settings;
    private final NexuraConfig config;

    AuthMails(ReactiveMailer mailer, Mailer blockingMailer, SettingsService settings, NexuraConfig config) {
        this.mailer = mailer;
        this.blockingMailer = blockingMailer;
        this.settings = settings;
        this.config = config;
    }

    public void passwordReset(String to, String displayName, String token) {
        String site = siteTitle();
        send(to, "Passwort zurücksetzen – " + site, String.join("\n",
                "Hallo " + oneLine(displayName) + ",",
                "",
                "für dein Konto bei " + site + " wurde ein neues Passwort angefordert. Mit diesem Link legst du es fest:",
                "",
                link("/password-reset/" + token),
                "",
                "Der Link ist 30 Minuten gültig und funktioniert nur einmal. Nach dem Zurücksetzen werden alle",
                "angemeldeten Sitzungen beendet.",
                "",
                "Wenn du das nicht warst, kannst du diese E-Mail ignorieren; dein Passwort bleibt unverändert.",
                ""));
    }

    /** To the new address: the link that confirms it. */
    public void emailChange(String to, String displayName, String token) {
        String site = siteTitle();
        send(to, "Neue E-Mail-Adresse bestätigen – " + site, String.join("\n",
                "Hallo " + oneLine(displayName) + ",",
                "",
                "für dein Konto bei " + site + " soll künftig diese E-Mail-Adresse gelten. Mit diesem Link bestätigst",
                "du sie:",
                "",
                link("/account/email/" + token),
                "",
                "Der Link ist 24 Stunden gültig und funktioniert nur einmal. Bis dahin bleibt die bisherige Adresse",
                "gültig.",
                "",
                "Wenn du das nicht warst, kannst du diese E-Mail ignorieren; an deinem Konto ändert sich nichts.",
                ""));
    }

    /** To the previous address after the change, so that the owner notices a change they did not make. */
    public void emailChanged(String to, String displayName) {
        String site = siteTitle();
        send(to, "E-Mail-Adresse geändert – " + site, String.join("\n",
                "Hallo " + oneLine(displayName) + ",",
                "",
                "die E-Mail-Adresse deines Kontos bei " + site + " wurde gerade geändert. Mails zum Konto, etwa zum",
                "Zurücksetzen des Passworts, gehen ab jetzt an die neue Adresse.",
                "",
                "Wenn du das nicht warst, wende dich bitte sofort an die Administration der Website.",
                ""));
    }

    /**
     * @param blocking send now and throw if that fails (bootstrap), instead of in the background
     */
    public void invitation(String to, String displayName, String username, String token, boolean blocking) {
        String site = siteTitle();
        String subject = "Einladung zu " + site;
        String text = String.join("\n",
                "Hallo " + oneLine(displayName) + ",",
                "",
                "für dich wurde ein Konto bei " + site + " angelegt (Benutzername: " + oneLine(username) + ").",
                "Mit diesem Link legst du dein Passwort fest:",
                "",
                link("/invite/" + token),
                "",
                "Der Link ist 48 Stunden gültig und funktioniert nur einmal.",
                "");
        if (blocking) {
            blockingMailer.send(Mail.withText(to, oneLine(subject), text));
        } else {
            send(to, subject, text);
        }
    }

    private void send(String to, String subject, String text) {
        mailer.send(Mail.withText(to, oneLine(subject), text))
                .subscribe().with(ok -> { }, e -> LOG.errorf("Sending an e-mail failed: %s", e.getMessage()));
    }

    private String link(String path) {
        String base = config.site().baseUrl()
                .orElseThrow(() -> new IllegalStateException("nexura.site.base-url is not set"));
        return base.replaceAll("/+$", "") + path;
    }

    private String siteTitle() {
        return oneLine(settings.site().title());
    }

    /** No line breaks from data in headers or the greeting. */
    private static String oneLine(String value) {
        return value == null ? "" : value.replaceAll("[\\r\\n\\t]+", " ").strip();
    }
}

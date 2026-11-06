package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.content.Content;
import de.mwmrs.nexura.core.link.SiteUrls;
import de.mwmrs.nexura.core.setting.SettingsService;
import de.mwmrs.nexura.core.user.AppUser;
import de.mwmrs.nexura.core.user.UserService;
import de.mwmrs.nexura.plugin.notify.StaffNotifier;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.reactive.ReactiveMailer;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import java.util.List;
import java.util.Objects;
import org.jboss.logging.Logger;

/**
 * Mails from plugins to the staff of a content (SPEC §9, §12): active admins and editors who see
 * it in the admin, and its author with the role {@code author}. Plain text, links from
 * {@code nexura.site.base-url}, sent in the background.
 */
@ApplicationScoped
public class PluginNotifier implements StaffNotifier {

    private static final Logger LOG = Logger.getLogger(PluginNotifier.class);

    private final EntityManager entityManager;
    private final UserService users;
    private final PluginEditorial editorial;
    private final ReactiveMailer mailer;
    private final SettingsService settings;
    private final SiteUrls urls;

    PluginNotifier(EntityManager entityManager, UserService users, PluginEditorial editorial, ReactiveMailer mailer,
            SettingsService settings, SiteUrls urls) {
        this.entityManager = entityManager;
        this.users = users;
        this.editorial = editorial;
        this.mailer = mailer;
        this.settings = settings;
        this.urls = urls;
    }

    @Override
    @Transactional
    public void notifyStaff(long contentId, String subject, String text, String adminPath, Long exceptUserId) {
        Content content = entityManager.find(Content.class, contentId);
        if (content == null) {
            return;
        }
        String site = oneLine(settings.site().title());
        String body = text.strip() + "\n\n" + urls.absolute("/admin" + adminPath) + "\n";
        for (AppUser user : recipients(content)) {
            if (Objects.equals(user.id, exceptUserId)) {
                continue;
            }
            Viewer viewer = users.viewerFor(user.username);
            if (!editorial.visible(viewer, contentId)) {
                continue;
            }
            mailer.send(Mail.withText(user.email, oneLine(subject) + " – " + site, body))
                    .subscribe().with(ok -> { }, e -> LOG.errorf("Sending a plugin mail failed: %s", e.getMessage()));
        }
    }

    List<AppUser> recipients(Content content) {
        return entityManager.createQuery("""
                        from AppUser u
                        where u.active = true and u.email is not null
                          and (u.role in :moderators or (u.role = :author and u.id = :owner))
                        order by u.id""", AppUser.class)
                .setParameter("moderators", List.of(Role.ADMIN, Role.EDITOR))
                .setParameter("author", Role.AUTHOR)
                .setParameter("owner", content.authorId == null ? -1L : content.authorId)
                .getResultList();
    }

    private static String oneLine(String value) {
        return value == null ? "" : value.replaceAll("[\\r\\n\\t]+", " ").strip();
    }
}

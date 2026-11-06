package de.mwmrs.nexura.plugins.comments;

import de.mwmrs.nexura.plugin.PluginSettings;
import de.mwmrs.nexura.plugin.PluginUser;
import de.mwmrs.nexura.plugin.Visitor;
import de.mwmrs.nexura.plugin.content.ContentAccess;
import de.mwmrs.nexura.plugin.content.ContentInfo;
import de.mwmrs.nexura.plugin.notify.StaffNotifier;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;
import java.util.Optional;
import org.jboss.logging.Logger;

/**
 * Tells the moderators about a comment that waits for approval (SPEC §9), if the setting
 * {@code notify} is on. The mail names the content and the commenter, never the text.
 */
@ApplicationScoped
public class CommentNotifications {

    private static final Logger LOG = Logger.getLogger(CommentNotifications.class);

    private final PluginSettings settings;
    private final Visitor visitor;
    private final ContentAccess contents;
    private final StaffNotifier notifier;

    CommentNotifications(PluginSettings settings, Visitor visitor, ContentAccess contents, StaffNotifier notifier) {
        this.settings = settings;
        this.visitor = visitor;
        this.contents = contents;
        this.notifier = notifier;
    }

    void created(@Observes(during = TransactionPhase.AFTER_SUCCESS) CommentCreated event) {
        if (!event.status().equals("pending") || !Comments.Settings.of(settings).notifyModerators()) {
            return;
        }
        try {
            Optional<ContentInfo> content = contents.readable(event.contentId());
            Optional<PluginUser> author = visitor.user();
            if (content.isEmpty() || author.isEmpty()) {
                return;
            }
            notifier.notifyStaff(event.contentId(), "Neuer Kommentar wartet auf Freigabe",
                    author.get().displayName() + " hat „" + content.get().title() + "“ kommentiert. Der Kommentar"
                            + "\nwartet auf Freigabe:",
                    Comments.ADMIN_PAGE, author.get().id());
        } catch (RuntimeException e) {
            LOG.errorf(e, "Notifying the moderators of comment %d failed", event.commentId());
        }
    }
}

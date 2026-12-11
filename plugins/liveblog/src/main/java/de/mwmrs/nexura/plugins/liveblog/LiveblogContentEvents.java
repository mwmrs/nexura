package de.mwmrs.nexura.plugins.liveblog;

import de.mwmrs.nexura.plugin.ForPlugin;
import de.mwmrs.nexura.plugin.event.ContentSaved;
import de.mwmrs.nexura.plugin.event.ContentTrashed;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;

/**
 * Ends the streams of a post when it is saved or trashed: its status, visibility, ACL inheritance
 * or format may have changed. Browsers reconnect, and the access check runs again. Other changes of
 * access (the post's access list, groups, accounts, sessions) fire no plugin event; they take
 * effect when the stream reaches its maximum age ({@link LiveblogHub#MAX_AGE}).
 */
@ApplicationScoped
public class LiveblogContentEvents {

    private final LiveblogHub hub;

    LiveblogContentEvents(LiveblogHub hub) {
        this.hub = hub;
    }

    void saved(@Observes(during = TransactionPhase.AFTER_SUCCESS) @ForPlugin(Liveblog.ID) ContentSaved event) {
        hub.closeAll(event.id());
    }

    void trashed(@Observes(during = TransactionPhase.AFTER_SUCCESS) @ForPlugin(Liveblog.ID) ContentTrashed event) {
        hub.closeAll(event.id());
    }
}

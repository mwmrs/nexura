package de.mwmrs.nexura.app.plugin;

import de.mwmrs.nexura.app.site.ViewerResolver;
import de.mwmrs.nexura.app.web.ClientAddress;
import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.admin.PluginEditorial;
import de.mwmrs.nexura.core.auth.CsrfTokens;
import de.mwmrs.nexura.core.auth.CurrentSession;
import de.mwmrs.nexura.core.auth.IpHasher;
import de.mwmrs.nexura.core.auth.SecurityEvents;
import de.mwmrs.nexura.core.auth.SessionState;
import de.mwmrs.nexura.core.plugin.PluginContentAccess;
import de.mwmrs.nexura.plugin.PluginUser;
import de.mwmrs.nexura.plugin.Visitor;
import de.mwmrs.nexura.plugin.content.ContentAccess;
import de.mwmrs.nexura.plugin.content.ContentInfo;
import de.mwmrs.nexura.plugin.content.EditorialAccess;
import de.mwmrs.nexura.plugin.content.EditorialInfo;
import de.mwmrs.nexura.plugin.security.FormSecurity;
import de.mwmrs.nexura.plugin.security.SecurityLog;
import io.quarkus.security.identity.SecurityIdentity;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.RequestScoped;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The request-bound services of {@code plugin-api} (SPEC §12): who is asking, content with their
 * permissions, form tokens and the audit log. Request-scoped, so application-scoped plugin beans
 * get a proxy that resolves to the current request.
 */
@RequestScoped
public class PluginRequestServices implements Visitor, ContentAccess, EditorialAccess, FormSecurity, SecurityLog {

    private final ViewerResolver viewers;
    private final SecurityIdentity identity;
    private final RoutingContext routing;
    private final ClientAddress clientAddress;
    private final IpHasher ipHasher;
    private final CsrfTokens csrf;
    private final PluginContentAccess contents;
    private final SecurityEvents events;
    private final PluginEditorial editorial;
    private String ipHash;

    PluginRequestServices(ViewerResolver viewers, SecurityIdentity identity, RoutingContext routing,
            ClientAddress clientAddress, IpHasher ipHasher, CsrfTokens csrf, PluginContentAccess contents,
            SecurityEvents events, PluginEditorial editorial) {
        this.editorial = editorial;
        this.viewers = viewers;
        this.identity = identity;
        this.routing = routing;
        this.clientAddress = clientAddress;
        this.ipHasher = ipHasher;
        this.csrf = csrf;
        this.contents = contents;
        this.events = events;
    }

    @Override
    public Optional<PluginUser> user() {
        Viewer viewer = viewers.viewer();
        return viewer.isAuthenticated()
                ? Optional.of(new PluginUser(viewer.userId(), viewer.displayName(), viewer.role().code()))
                : Optional.empty();
    }

    @Override
    public String ipHash() {
        if (ipHash == null) {
            String ip = clientAddress.of(routing.request());
            ipHash = ip == null ? null : ipHasher.hash(ip);
        }
        return ipHash;
    }

    @Override
    public Optional<ContentInfo> readable(long id) {
        return contents.readable(viewers.viewer(), id);
    }

    @Override
    public Set<Long> visibleIds() {
        return editorial.visibleIds(viewers.viewer());
    }

    @Override
    public Set<Long> ownIds() {
        return editorial.ownIds(viewers.viewer());
    }

    @Override
    public Map<Long, EditorialInfo> describe(Collection<Long> ids) {
        return editorial.describe(viewers.viewer(), ids);
    }

    @Override
    public Optional<EditorialInfo> writable(long id) {
        return editorial.writable(viewers.viewer(), id);
    }

    @Override
    public List<EditorialInfo> writable(String format, int limit) {
        return editorial.writable(viewers.viewer(), format, limit);
    }

    @Override
    public String csrfToken() {
        String session = sessionIdHash();
        return session == null ? null : csrf.forSession(session);
    }

    @Override
    public String issueStamp(String purpose) {
        String session = sessionIdHash();
        return session == null ? null : csrf.stamp(session, purpose);
    }

    @Override
    public Optional<Duration> stampAge(String purpose, String stamp, Duration maxAge) {
        String session = sessionIdHash();
        return session == null ? Optional.empty() : csrf.stampAge(session, purpose, stamp, maxAge);
    }

    @Override
    public void record(String pluginId, String event, Map<String, ?> details) {
        events.recordPlugin(pluginId, event, viewers.viewer().userId(), ipHash(), details);
    }

    /** The hash of a complete session; null for guests, pending sessions and test identities. */
    private String sessionIdHash() {
        if (identity.isAnonymous()) {
            return null;
        }
        CurrentSession session = identity.getAttribute(CurrentSession.ATTRIBUTE);
        return session != null && session.state() == SessionState.COMPLETE ? session.idHash() : null;
    }
}

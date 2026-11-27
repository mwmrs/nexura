package de.mwmrs.nexura.app.web;

import de.mwmrs.nexura.core.auth.CurrentSession;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.inject.Singleton;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import org.jboss.logging.Logger;
import org.jboss.resteasy.reactive.server.ServerResponseFilter;

/**
 * Logs refused requests (ASVS V16.3.2/V16.3.3): every 403, whether from the role checks, a content
 * or action right, CSRF or origin. One line in a fixed format with method, path (no query string,
 * control characters removed against log injection) and the user ID, never names, addresses or
 * tokens. Restricted content answers 404 like missing content and is not logged.
 */
@Singleton
public class RefusalLog {

    private static final Logger LOG = Logger.getLogger("nexura.authz.refused");

    private final SecurityIdentity identity;

    RefusalLog(SecurityIdentity identity) {
        this.identity = identity;
    }

    @ServerResponseFilter
    public void log(ContainerRequestContext request, ContainerResponseContext response) {
        if (response.getStatus() != 403) {
            return;
        }
        CurrentSession session = identity.isAnonymous() ? null : identity.getAttribute(CurrentSession.ATTRIBUTE);
        LOG.warn(line(request.getMethod(), request.getUriInfo().getPath(), session == null ? null : session.userId()));
    }

    static String line(String method, String path, Long userId) {
        String safePath = path.replaceAll("\\p{Cntrl}", "?");
        if (safePath.length() > 200) {
            safePath = safePath.substring(0, 200) + "…";
        }
        return "refused status=403 method=" + method + " path=" + safePath + " user=" + (userId == null ? "-" : userId);
    }
}

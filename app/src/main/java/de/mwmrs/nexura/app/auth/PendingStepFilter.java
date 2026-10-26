package de.mwmrs.nexura.app.auth;

import de.mwmrs.nexura.core.auth.CurrentSession;
import de.mwmrs.nexura.core.auth.SessionState;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.inject.Singleton;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.util.Optional;
import org.jboss.resteasy.reactive.server.ServerRequestFilter;

/**
 * Users in the middle of a login (second factor, mandatory 2FA setup, mandatory password change)
 * can reach only the page of their step and logout (SPEC §13.2). Everything else redirects there;
 * the API answers 401.
 */
@Singleton
public class PendingStepFilter {

    private final SecurityIdentity identity;

    PendingStepFilter(SecurityIdentity identity) {
        this.identity = identity;
    }

    @ServerRequestFilter
    public Optional<Response> enforceStep(ContainerRequestContext request) {
        CurrentSession session = identity.getAttribute(CurrentSession.ATTRIBUTE);
        if (session == null || session.state() == SessionState.COMPLETE) {
            return Optional.empty();
        }
        String path = request.getUriInfo().getPath();
        if (path.equals(session.state().stepPath()) || path.equals("/logout")) {
            return Optional.empty();
        }
        if (path.startsWith("/api/")) {
            return Optional.of(Response.status(401).header(HttpHeaders.CACHE_CONTROL, "private, no-store").build());
        }
        return Optional.of(Response.seeOther(URI.create(session.state().stepPath()))
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .build());
    }
}

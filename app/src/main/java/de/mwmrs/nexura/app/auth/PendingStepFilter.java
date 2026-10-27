package de.mwmrs.nexura.app.auth;

import de.mwmrs.nexura.core.auth.CurrentSession;
import de.mwmrs.nexura.core.auth.SessionState;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.inject.Singleton;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.util.Optional;
import org.jboss.resteasy.reactive.server.ServerRequestFilter;
import org.jboss.resteasy.reactive.server.ServerResponseFilter;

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

    /**
     * A cookie that no longer refers to a session is removed. Such a response must never be
     * stored by a shared cache, which would replay the Set-Cookie to other visitors.
     */
    @ServerResponseFilter
    public void clearStaleCookie(ContainerResponseContext response) {
        if (Boolean.TRUE.equals(identity.getAttribute(SessionIdentityProvider.STALE))
                && !response.getHeaders().containsKey(HttpHeaders.SET_COOKIE)) {
            response.getHeaders().add(HttpHeaders.SET_COOKIE, SessionCookies.clear(SessionCookies.SESSION));
            response.getHeaders().putSingle(HttpHeaders.CACHE_CONTROL, "private, no-store");
        }
    }
}

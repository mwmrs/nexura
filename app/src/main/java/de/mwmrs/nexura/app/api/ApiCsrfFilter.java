package de.mwmrs.nexura.app.api;

import de.mwmrs.nexura.app.web.Problem;
import de.mwmrs.nexura.core.auth.CsrfTokens;
import de.mwmrs.nexura.core.auth.CurrentSession;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.inject.Provider;
import jakarta.inject.Singleton;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.Response;
import java.util.Optional;
import java.util.Set;
import org.jboss.resteasy.reactive.server.ServerRequestFilter;

/**
 * Second CSRF line for the API (SPEC §13.3), after {@code OriginFilter}: state-changing requests
 * of a session must carry its token in {@value #HEADER}. The admin gets the token from
 * {@code GET /api/v1/auth/me}. Requests without a session are left to authentication (401).
 */
@Singleton
public class ApiCsrfFilter {

    public static final String HEADER = "X-CSRF-Token";

    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS");

    private final SecurityIdentity identity;
    // Filters are created at static init, before the configuration that CsrfTokens needs exists.
    private final Provider<CsrfTokens> csrf;

    ApiCsrfFilter(SecurityIdentity identity, Provider<CsrfTokens> csrf) {
        this.identity = identity;
        this.csrf = csrf;
    }

    @ServerRequestFilter
    public Optional<Response> checkToken(ContainerRequestContext request) {
        if (SAFE_METHODS.contains(request.getMethod()) || !request.getUriInfo().getPath().startsWith("/api/")) {
            return Optional.empty();
        }
        CurrentSession session = identity.getAttribute(CurrentSession.ATTRIBUTE);
        if (session == null || csrf.get().validForSession(session.idHash(), request.getHeaderString(HEADER))) {
            return Optional.empty();
        }
        return Optional.of(Response.status(403)
                .type(Problem.MEDIA_TYPE)
                .entity(Problem.of(403, "Forbidden"))
                .build());
    }
}

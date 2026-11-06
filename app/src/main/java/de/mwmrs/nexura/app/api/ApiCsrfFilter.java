package de.mwmrs.nexura.app.api;

import de.mwmrs.nexura.app.web.Problem;
import de.mwmrs.nexura.core.auth.CsrfTokens;
import de.mwmrs.nexura.core.auth.CurrentSession;
import de.mwmrs.nexura.plugin.security.FormPost;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.inject.Provider;
import jakarta.inject.Singleton;
import jakarta.ws.rs.container.ResourceInfo;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.lang.reflect.Method;
import java.util.Deque;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.jboss.resteasy.reactive.server.ServerRequestFilter;
import org.jboss.resteasy.reactive.server.WithFormRead;
import org.jboss.resteasy.reactive.server.core.ResteasyReactiveRequestContext;
import org.jboss.resteasy.reactive.server.core.multipart.FormData;
import org.jboss.resteasy.reactive.server.multipart.FormValue;
import org.jboss.resteasy.reactive.server.spi.ResteasyReactiveContainerRequestContext;

/**
 * Second CSRF line for the API (SPEC §13.3), after {@code OriginFilter}: state-changing requests
 * of a session must carry its token in {@value #HEADER}. The admin gets the token from
 * {@code GET /api/v1/auth/me}. Requests without a session are left to authentication (401).
 *
 * <p>Plugin endpoints marked {@link FormPost} receive plain HTML forms from the site instead; they
 * must be {@code application/x-www-form-urlencoded} and carry the token in the form field
 * {@value FormPost#FIELD}. {@link WithFormRead} makes RESTEasy Reactive read form bodies before
 * this filter (only for endpoints that take forms); the endpoint gets the same parsed form, so the
 * body is read once.
 */
@Singleton
public class ApiCsrfFilter {

    public static final String HEADER = "X-CSRF-Token";

    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS");

    private final SecurityIdentity identity;
    // Filters are created at static init, before the configuration that CsrfTokens needs exists.
    private final Provider<CsrfTokens> csrf;
    private final ConcurrentHashMap<Method, Boolean> formPosts = new ConcurrentHashMap<>();

    ApiCsrfFilter(SecurityIdentity identity, Provider<CsrfTokens> csrf) {
        this.identity = identity;
        this.csrf = csrf;
    }

    @ServerRequestFilter
    @WithFormRead
    public Optional<Response> checkToken(ResteasyReactiveContainerRequestContext request, ResourceInfo resource) {
        if (SAFE_METHODS.contains(request.getMethod()) || !request.getUriInfo().getPath().startsWith("/api/")) {
            return Optional.empty();
        }
        CurrentSession session = identity.getAttribute(CurrentSession.ATTRIBUTE);
        if (session == null) {
            return Optional.empty();
        }
        String token = isFormPost(resource) ? formToken(request) : request.getHeaderString(HEADER);
        return csrf.get().validForSession(session.idHash(), token) ? Optional.empty() : Optional.of(forbidden());
    }

    private boolean isFormPost(ResourceInfo resource) {
        Method method = resource == null ? null : resource.getResourceMethod();
        return method != null && formPosts.computeIfAbsent(method, m -> m.isAnnotationPresent(FormPost.class));
    }

    /** The single form field with the token; null for another content type or a missing or repeated field. */
    private static String formToken(ResteasyReactiveContainerRequestContext request) {
        MediaType type = request.getMediaType();
        if (type == null || !MediaType.APPLICATION_FORM_URLENCODED_TYPE.isCompatible(type)
                || !(request.getServerRequestContext() instanceof ResteasyReactiveRequestContext context)) {
            return null;
        }
        FormData form = context.getFormData();
        Deque<FormValue> values = form == null ? null : form.get(FormPost.FIELD);
        if (values == null || values.size() != 1 || values.getFirst().isFileItem()) {
            return null;
        }
        return values.getFirst().getValue();
    }

    private static Response forbidden() {
        return Response.status(403)
                .type(Problem.MEDIA_TYPE)
                .entity(Problem.of(403, "Forbidden"))
                .build();
    }
}

package de.mwmrs.nexura.app.api;

import de.mwmrs.nexura.app.web.AdminNetworks;
import de.mwmrs.nexura.app.web.Problem;
import io.quarkus.security.Authenticated;
import io.vertx.core.http.HttpServerRequest;
import jakarta.annotation.security.DenyAll;
import jakarta.annotation.security.PermitAll;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Provider;
import jakarta.inject.Singleton;
import jakarta.ws.rs.container.ResourceInfo;
import jakarta.ws.rs.core.Response;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.jboss.resteasy.reactive.server.ServerRequestFilter;

/**
 * Closes the staff endpoints of the API outside the allowed admin networks (SPEC §13.4, see
 * {@link AdminNetworks}): every endpoint whose effective annotation is {@code @RolesAllowed}.
 * Endpoints for any signed-in user ({@code @Authenticated}, e.g. {@code auth/me} and the comment
 * form of members) stay open. Runs after authentication, so a caller without a session still
 * gets 401 from the security checks.
 */
@Singleton
public class AdminNetworkFilter {

    // Filters are created at static init, before the configuration is available.
    private final Provider<AdminNetworks> networks;
    private final Map<Method, Boolean> staffOnly = new ConcurrentHashMap<>();

    AdminNetworkFilter(Provider<AdminNetworks> networks) {
        this.networks = networks;
    }

    @ServerRequestFilter
    public Optional<Response> check(HttpServerRequest request, ResourceInfo resource) {
        Method method = resource == null ? null : resource.getResourceMethod();
        if (method == null
                || !staffOnly.computeIfAbsent(method, m -> isStaffOnly(m, resource.getResourceClass()))
                || networks.get().allows(request)) {
            return Optional.empty();
        }
        return Optional.of(Response.status(404).type(Problem.MEDIA_TYPE).entity(Problem.of(404, "Not Found")).build());
    }

    /** The method's own security annotation wins over the class's (as in Quarkus' checks). */
    static boolean isStaffOnly(Method method, Class<?> type) {
        if (hasSecurityAnnotation(method)) {
            return method.isAnnotationPresent(RolesAllowed.class);
        }
        return type != null && type.isAnnotationPresent(RolesAllowed.class);
    }

    private static boolean hasSecurityAnnotation(Method method) {
        return method.isAnnotationPresent(RolesAllowed.class) || method.isAnnotationPresent(PermitAll.class)
                || method.isAnnotationPresent(DenyAll.class) || method.isAnnotationPresent(Authenticated.class);
    }
}

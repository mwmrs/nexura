package de.mwmrs.nexura.app.site;

import de.mwmrs.nexura.app.web.Problem;
import de.mwmrs.nexura.core.auth.ReauthRequiredException;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

/**
 * Sensitive actions without a fresh confirmation (SPEC §13.3): account pages go to the
 * re-authentication page first; the API answers 403 with {@link Problem#REAUTH_REQUIRED}, and the
 * admin sends the browser there with {@code ?next=/admin/…}.
 */
public class ReauthRequiredMapper {

    @ServerExceptionMapper
    public Response map(ReauthRequiredException exception, UriInfo uri) {
        if (uri.getRequestUri().getPath().startsWith("/api/")) {
            return Response.status(403).type(Problem.MEDIA_TYPE).entity(Problem.reauthRequired()).build();
        }
        return AuthPages.redirect("/account/reauth?next=%2Faccount");
    }
}

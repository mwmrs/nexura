package de.mwmrs.nexura.app.api;

import de.mwmrs.nexura.app.site.ViewerResolver;
import de.mwmrs.nexura.app.web.ClientAddress;
import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.auth.Client;
import de.mwmrs.nexura.core.auth.CurrentSession;
import io.quarkus.security.identity.SecurityIdentity;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.RequestScoped;
import jakarta.ws.rs.NotAuthorizedException;

/** Who makes the current API request: viewer, session and client address. */
@RequestScoped
class Caller {

    private final ViewerResolver viewers;
    private final SecurityIdentity identity;
    private final ClientAddress clientAddress;
    private final RoutingContext routing;

    Caller(ViewerResolver viewers, SecurityIdentity identity, ClientAddress clientAddress, RoutingContext routing) {
        this.viewers = viewers;
        this.identity = identity;
        this.clientAddress = clientAddress;
        this.routing = routing;
    }

    Viewer viewer() {
        return viewers.viewer();
    }

    /** The complete session behind the request; re-authentication is checked against it. */
    CurrentSession session() {
        CurrentSession session = identity.getAttribute(CurrentSession.ATTRIBUTE);
        if (session == null) {
            throw new NotAuthorizedException("Session");
        }
        return session;
    }

    Client client() {
        return new Client(clientAddress.of(routing.request()), routing.request().getHeader("User-Agent"));
    }
}

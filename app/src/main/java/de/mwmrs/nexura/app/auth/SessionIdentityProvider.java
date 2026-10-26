package de.mwmrs.nexura.app.auth;

import de.mwmrs.nexura.core.auth.CurrentSession;
import de.mwmrs.nexura.core.auth.SessionService;
import de.mwmrs.nexura.core.auth.SessionState;
import io.quarkus.security.identity.AuthenticationRequestContext;
import io.quarkus.security.identity.IdentityProvider;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.vertx.http.runtime.security.HttpSecurityUtils;
import io.smallrye.mutiny.Uni;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Locale;

/**
 * Resolves the session token. Only complete sessions yield an authenticated identity, with the
 * global role as security role. Pending sessions (2FA, setup, password change) stay anonymous and
 * carry their state, so that {@link PendingStepFilter} can send them to their step. An unknown or
 * expired token is anonymous too: a stale cookie must never break the public site.
 */
@ApplicationScoped
public class SessionIdentityProvider implements IdentityProvider<SessionAuthenticationRequest> {

    /** Attribute of anonymous identities whose cookie no longer refers to a session. */
    public static final String STALE = "nexura.session.stale";

    /** Routing context key: step page of a pending session, for the challenge of protected pages. */
    static final String PENDING_STEP = "nexura.session.pending-step";

    private final SessionService sessions;

    SessionIdentityProvider(SessionService sessions) {
        this.sessions = sessions;
    }

    @Override
    public Class<SessionAuthenticationRequest> getRequestType() {
        return SessionAuthenticationRequest.class;
    }

    @Override
    public Uni<SecurityIdentity> authenticate(SessionAuthenticationRequest request, AuthenticationRequestContext context) {
        RoutingContext routing = HttpSecurityUtils.getRoutingContextAttribute(request);
        return context.runBlocking(() -> sessions.resolve(request.token())
                .map(session -> {
                    if (routing != null && session.state() != SessionState.COMPLETE) {
                        routing.put(PENDING_STEP, session.state().stepPath());
                    }
                    return identity(session);
                })
                .orElseGet(() -> QuarkusSecurityIdentity.builder().setAnonymous(true).addAttribute(STALE, true)
                        .build()));
    }

    static SecurityIdentity identity(CurrentSession session) {
        if (session.state() != SessionState.COMPLETE) {
            return QuarkusSecurityIdentity.builder()
                    .setAnonymous(true)
                    .addAttribute(CurrentSession.ATTRIBUTE, session)
                    .build();
        }
        return QuarkusSecurityIdentity.builder()
                .setPrincipal(new QuarkusPrincipal(session.username()))
                .addRole(session.role().name().toLowerCase(Locale.ROOT))
                .addAttribute(CurrentSession.ATTRIBUTE, session)
                .build();
    }
}

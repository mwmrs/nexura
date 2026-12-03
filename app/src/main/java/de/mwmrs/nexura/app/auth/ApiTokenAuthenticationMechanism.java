package de.mwmrs.nexura.app.auth;

import io.quarkus.security.identity.IdentityProviderManager;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.identity.request.AuthenticationRequest;
import io.quarkus.vertx.http.runtime.security.ChallengeData;
import io.quarkus.vertx.http.runtime.security.HttpAuthenticationMechanism;
import io.smallrye.mutiny.Uni;
import io.vertx.core.http.HttpHeaders;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Locale;
import java.util.Set;

/**
 * Authenticates machine clients on {@code /api/v1/*} with {@code Authorization: Bearer nx_…}
 * (SPEC §13.6). Runs after {@link SessionAuthenticationMechanism}: a request with a session cookie
 * is a browser request and keeps its CSRF protection. Elsewhere the header is ignored. A bearer
 * header with an unknown, expired or no longer usable token fails the request with 401 instead of
 * falling back to a guest, so that the client sees the problem.
 *
 * <p>Token requests carry no {@code CurrentSession}: the CSRF check of the API applies to sessions
 * only (a token is not sent by the browser on its own, so there is nothing to forge), and endpoints
 * that need a session or a fresh re-authentication refuse them.
 */
@ApplicationScoped
public class ApiTokenAuthenticationMechanism implements HttpAuthenticationMechanism {

    private static final String SCHEME = "bearer ";

    @Override
    public Uni<SecurityIdentity> authenticate(RoutingContext context, IdentityProviderManager identityProviderManager) {
        String header = context.request().getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !context.normalizedPath().startsWith("/api/v1/")
                || header.length() <= SCHEME.length()
                || !header.substring(0, SCHEME.length()).toLowerCase(Locale.ROOT).equals(SCHEME)) {
            return Uni.createFrom().nullItem();
        }
        return identityProviderManager.authenticate(
                new ApiTokenAuthenticationRequest(header.substring(SCHEME.length()).strip()));
    }

    @Override
    public Uni<ChallengeData> getChallenge(RoutingContext context) {
        return Uni.createFrom().item(new ChallengeData(401, "WWW-Authenticate", "Bearer"));
    }

    @Override
    public Set<Class<? extends AuthenticationRequest>> getCredentialTypes() {
        return Set.of(ApiTokenAuthenticationRequest.class);
    }

    /** After the session cookie. */
    @Override
    public int getPriority() {
        return DEFAULT_PRIORITY - 100;
    }
}

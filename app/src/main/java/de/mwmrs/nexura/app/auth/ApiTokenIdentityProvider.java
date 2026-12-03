package de.mwmrs.nexura.app.auth;

import de.mwmrs.nexura.core.auth.ApiTokens;
import io.quarkus.security.AuthenticationFailedException;
import io.quarkus.security.identity.AuthenticationRequestContext;
import io.quarkus.security.identity.IdentityProvider;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Locale;

/**
 * Resolves an API token (SPEC §13.6) to an identity with the user's role and the attribute
 * {@value #TOKEN_ID}; an unusable token fails authentication.
 */
@ApplicationScoped
public class ApiTokenIdentityProvider implements IdentityProvider<ApiTokenAuthenticationRequest> {

    /** Identity attribute: ID of the API token the request authenticated with. */
    public static final String TOKEN_ID = "nexura.api-token";

    private final ApiTokens tokens;

    ApiTokenIdentityProvider(ApiTokens tokens) {
        this.tokens = tokens;
    }

    @Override
    public Class<ApiTokenAuthenticationRequest> getRequestType() {
        return ApiTokenAuthenticationRequest.class;
    }

    @Override
    public Uni<SecurityIdentity> authenticate(ApiTokenAuthenticationRequest request, AuthenticationRequestContext context) {
        return context.runBlocking(() -> tokens.resolve(request.token())
                .map(holder -> (SecurityIdentity) QuarkusSecurityIdentity.builder()
                        .setPrincipal(new QuarkusPrincipal(holder.username()))
                        .addRole(holder.role().name().toLowerCase(Locale.ROOT))
                        .addAttribute(TOKEN_ID, holder.tokenId())
                        .build())
                .orElseThrow(AuthenticationFailedException::new));
    }
}

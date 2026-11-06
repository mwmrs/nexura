package de.mwmrs.nexura.app.auth;

import de.mwmrs.nexura.core.auth.Tokens;
import de.mwmrs.nexura.core.site.SafeRedirect;
import io.quarkus.security.identity.IdentityProviderManager;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.identity.request.AuthenticationRequest;
import io.quarkus.vertx.http.runtime.security.ChallengeData;
import io.quarkus.vertx.http.runtime.security.HttpAuthenticationMechanism;
import io.quarkus.vertx.http.runtime.security.HttpSecurityUtils;
import io.smallrye.mutiny.Uni;
import io.vertx.core.http.Cookie;
import io.vertx.core.http.HttpHeaders;
import io.vertx.core.http.HttpMethod;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;

/**
 * Authenticates requests with the session cookie, for the website and the API alike. The lookup
 * runs in {@link SessionIdentityProvider}; without a (well-formed) cookie the request stays
 * anonymous.
 */
@ApplicationScoped
public class SessionAuthenticationMechanism implements HttpAuthenticationMechanism {

    @Override
    public Uni<SecurityIdentity> authenticate(RoutingContext context, IdentityProviderManager identityProviderManager) {
        Cookie cookie = context.request().getCookie(SessionCookies.SESSION);
        if (cookie == null || !Tokens.wellFormed(cookie.getValue())) {
            return Uni.createFrom().nullItem();
        }
        SessionAuthenticationRequest request = new SessionAuthenticationRequest(cookie.getValue());
        HttpSecurityUtils.setRoutingContextAttribute(request, context);
        return identityProviderManager.authenticate(request);
    }

    /**
     * Pages of the website (e.g. {@code /account}) send anonymous visitors to the login page and
     * back afterwards, and a pending login to its step. Plain HTML forms that pages post to plugin
     * endpoints ({@code @FormPost}) are sent the same way, back to the page they came from (the
     * typed text is lost). The API and other non-GET requests get a plain 401.
     */
    @Override
    public Uni<ChallengeData> getChallenge(RoutingContext context) {
        String path = context.normalizedPath();
        if (context.request().method() == HttpMethod.GET && !path.startsWith("/api/")) {
            String step = context.get(SessionIdentityProvider.PENDING_STEP);
            if (step != null) {
                return Uni.createFrom().item(new ChallengeData(303, HttpHeaders.LOCATION, step));
            }
            String query = context.request().query();
            String next = SafeRedirect.of(query == null ? path : path + "?" + query);
            return Uni.createFrom().item(new ChallengeData(302, HttpHeaders.LOCATION,
                    "/login?next=" + URLEncoder.encode(next, StandardCharsets.UTF_8)));
        }
        if (isPluginForm(context)) {
            String step = context.get(SessionIdentityProvider.PENDING_STEP);
            String location = step != null ? step
                    : "/login?next=" + URLEncoder.encode(SafeRedirect.of(refererPath(context)), StandardCharsets.UTF_8);
            return Uni.createFrom().item(new ChallengeData(303, HttpHeaders.LOCATION, location));
        }
        return Uni.createFrom().item(new ChallengeData(401, null, null));
    }

    private static boolean isPluginForm(RoutingContext context) {
        String type = context.request().getHeader(HttpHeaders.CONTENT_TYPE);
        return context.request().method() == HttpMethod.POST
                && context.normalizedPath().startsWith("/api/v1/plugins/")
                && type != null && type.toLowerCase(Locale.ROOT).startsWith("application/x-www-form-urlencoded");
    }

    /** Path and query of the page that sent the form; {@code /} if there is no usable referrer. */
    private static String refererPath(RoutingContext context) {
        String referer = context.request().getHeader(HttpHeaders.REFERER);
        if (referer == null) {
            return "/";
        }
        try {
            URI uri = new URI(referer);
            String path = uri.getRawPath();
            if (path == null || path.isEmpty()) {
                return "/";
            }
            return uri.getRawQuery() == null ? path : path + "?" + uri.getRawQuery();
        } catch (URISyntaxException e) {
            return "/";
        }
    }

    @Override
    public Set<Class<? extends AuthenticationRequest>> getCredentialTypes() {
        return Set.of(SessionAuthenticationRequest.class);
    }
}

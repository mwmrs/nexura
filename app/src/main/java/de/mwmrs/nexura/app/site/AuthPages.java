package de.mwmrs.nexura.app.site;

import de.mwmrs.nexura.app.auth.SessionCookies;
import de.mwmrs.nexura.app.web.ClientAddress;
import de.mwmrs.nexura.core.auth.Client;
import de.mwmrs.nexura.core.auth.CsrfTokens;
import de.mwmrs.nexura.core.auth.CurrentSession;
import de.mwmrs.nexura.core.auth.Tokens;
import de.mwmrs.nexura.core.site.SiteService;
import de.mwmrs.nexura.core.view.AuthView;
import io.quarkus.security.identity.SecurityIdentity;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.RequestScoped;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.NewCookie;
import jakarta.ws.rs.core.Request;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * Shared plumbing of the account pages (login, account, password reset): CSRF tokens, the
 * current session, the client and rendering through the theme. No decisions; those are in the
 * core services.
 */
@RequestScoped
public class AuthPages {

    /** Shown when a form token is missing or wrong (e.g. an old tab). */
    static final String FORM_EXPIRED = "Das Formular ist abgelaufen. Bitte erneut versuchen.";

    private final SiteService site;
    private final SiteResponses responses;
    private final ViewerResolver viewers;
    private final CsrfTokens csrf;
    private final ClientAddress clientAddress;
    private final SecurityIdentity identity;
    private final RoutingContext routing;

    AuthPages(SiteService site, SiteResponses responses, ViewerResolver viewers, CsrfTokens csrf,
            ClientAddress clientAddress, SecurityIdentity identity, RoutingContext routing) {
        this.site = site;
        this.responses = responses;
        this.viewers = viewers;
        this.csrf = csrf;
        this.clientAddress = clientAddress;
        this.identity = identity;
        this.routing = routing;
    }

    /** The session of this request, complete or pending; empty for anonymous visitors. */
    Optional<CurrentSession> session() {
        return Optional.ofNullable(identity.getAttribute(CurrentSession.ATTRIBUTE));
    }

    Client client() {
        return new Client(clientAddress.of(routing.request()), routing.request().getHeader("User-Agent"));
    }

    String sessionToken(CurrentSession session) {
        return csrf.forSession(session.idHash());
    }

    boolean validSessionToken(CurrentSession session, String token) {
        return csrf.validForSession(session.idHash(), token);
    }

    /** Value of the pre-session cookie, or a new one (then {@link #preSessionCookie} must be sent). */
    String preSession(String cookie) {
        return Tokens.wellFormed(cookie) ? cookie : Tokens.random();
    }

    String preSessionToken(String preSession) {
        return csrf.forPreSession(preSession);
    }

    boolean validPreSessionToken(String cookie, String token) {
        return csrf.validForPreSession(cookie, token);
    }

    static NewCookie preSessionCookie(String preSession) {
        return SessionCookies.set(SessionCookies.PRE_SESSION, preSession);
    }

    Response render(String template, AuthView view, int status, Request request, NewCookie... cookies) {
        Response response = responses.of(site.authPage(viewers.viewer(), routing.normalizedPath(), template, view, status),
                request);
        if (cookies.length == 0) {
            return response;
        }
        return Response.fromResponse(response).cookie(cookies).build();
    }

    /** 303 to a local path, never cached. */
    static Response redirect(String location, NewCookie... cookies) {
        return Response.seeOther(URI.create(location))
                .header(HttpHeaders.CACHE_CONTROL, SiteResponses.NO_STORE)
                .cookie(cookies)
                .build();
    }

    static String withNext(String path, String next) {
        return next == null || next.equals("/") ? path : path + "?next=" + URLEncoder.encode(next, StandardCharsets.UTF_8);
    }
}

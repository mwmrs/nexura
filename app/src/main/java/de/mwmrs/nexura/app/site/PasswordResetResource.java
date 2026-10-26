package de.mwmrs.nexura.app.site;

import de.mwmrs.nexura.app.auth.SessionCookies;
import de.mwmrs.nexura.core.auth.PasswordResetService;
import de.mwmrs.nexura.core.view.AuthView;
import jakarta.annotation.security.PermitAll;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.CookieParam;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Request;
import jakarta.ws.rs.core.Response;
import java.util.Optional;

/**
 * {@code /password-reset} (SPEC §8.1, §13.1): request a link, then set a new password. The token
 * from the e-mail is moved out of the URL into a cookie at once, so that it does not end up in
 * logs, the history or referrers.
 */
@Path("password-reset")
@PermitAll
@Produces(MediaType.TEXT_HTML)
public class PasswordResetResource {

    private final PasswordResetService resets;
    private final AuthPages pages;

    @Context
    Request request;

    PasswordResetResource(PasswordResetService resets, AuthPages pages) {
        this.resets = resets;
        this.pages = pages;
    }

    @GET
    public Response requestForm(@CookieParam(SessionCookies.PRE_SESSION) String pre) {
        String preSession = pages.preSession(pre);
        return pages.render("password-reset", AuthView.of("request", pages.preSessionToken(preSession)), 200, request,
                AuthPages.preSessionCookie(preSession));
    }

    @POST
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response requestLink(@FormParam("email") String email, @FormParam("csrf") String csrf,
            @CookieParam(SessionCookies.PRE_SESSION) String pre) {
        if (!pages.validPreSessionToken(pre, csrf)) {
            String preSession = pages.preSession(null);
            return pages.render("password-reset", AuthView.of("request", pages.preSessionToken(preSession))
                    .withError(AuthPages.FORM_EXPIRED), 400, request, AuthPages.preSessionCookie(preSession));
        }
        resets.request(email, pages.client());
        return pages.render("password-reset", AuthView.of("sent", null), 200, request);
    }

    /** The link from the e-mail. */
    @GET
    @Path("{token: [A-Za-z0-9_-]{22,64}}")
    public Response fromMail(@PathParam("token") String token, @CookieParam(SessionCookies.PRE_SESSION) String pre) {
        return AuthPages.redirect("/password-reset/new", SessionCookies.token(token, PasswordResetService.VALIDITY),
                AuthPages.preSessionCookie(pages.preSession(pre)));
    }

    @GET
    @Path("new")
    public Response newPasswordForm(@CookieParam(SessionCookies.TOKEN) String token,
            @CookieParam(SessionCookies.PRE_SESSION) String pre) {
        if (!resets.valid(token, pages.client())) {
            return invalid();
        }
        String preSession = pages.preSession(pre);
        return pages.render("password-reset", AuthView.of("new", pages.preSessionToken(preSession)), 200, request,
                AuthPages.preSessionCookie(preSession));
    }

    @POST
    @Path("new")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response setPassword(@FormParam("password") String password, @FormParam("repeat") String repeat,
            @FormParam("csrf") String csrf, @CookieParam(SessionCookies.TOKEN) String token,
            @CookieParam(SessionCookies.PRE_SESSION) String pre) {
        if (!pages.validPreSessionToken(pre, csrf)) {
            String preSession = pages.preSession(null);
            return pages.render("password-reset", AuthView.of("new", pages.preSessionToken(preSession))
                    .withError(AuthPages.FORM_EXPIRED), 400, request, AuthPages.preSessionCookie(preSession));
        }
        AuthView form = AuthView.of("new", pages.preSessionToken(pre));
        Optional<String> error = resets.complete(token, password, repeat, pages.client());
        if (error.isEmpty()) {
            return pages.render("password-reset", AuthView.of("done", null)
                    .withNotice("Dein neues Passwort ist gespeichert. Alle bisherigen Sitzungen wurden beendet."), 200,
                    request, SessionCookies.clear(SessionCookies.TOKEN), SessionCookies.clear(SessionCookies.SESSION));
        }
        if (error.get().equals(PasswordResetService.INVALID)) {
            return invalid();
        }
        return pages.render("password-reset", form.withError(error.get()), 200, request);
    }

    private Response invalid() {
        return pages.render("password-reset", AuthView.of("invalid", null), 410, request,
                SessionCookies.clear(SessionCookies.TOKEN));
    }
}

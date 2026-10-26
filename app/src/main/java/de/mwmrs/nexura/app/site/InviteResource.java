package de.mwmrs.nexura.app.site;

import de.mwmrs.nexura.app.auth.SessionCookies;
import de.mwmrs.nexura.core.auth.InvitationService;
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
 * {@code /invite/{token}} (SPEC §8.1, §13.1): accept an invitation by choosing the first password.
 * Like the reset link, the token leaves the URL right away. Accounts above member set up 2FA at
 * their first login.
 */
@Path("invite")
@PermitAll
@Produces(MediaType.TEXT_HTML)
public class InviteResource {

    private final InvitationService invitations;
    private final AuthPages pages;

    @Context
    Request request;

    InviteResource(InvitationService invitations, AuthPages pages) {
        this.invitations = invitations;
        this.pages = pages;
    }

    @GET
    @Path("{token: [A-Za-z0-9_-]{22,64}}")
    public Response fromMail(@PathParam("token") String token, @CookieParam(SessionCookies.PRE_SESSION) String pre) {
        return AuthPages.redirect("/invite/accept", SessionCookies.token(token, InvitationService.VALIDITY),
                AuthPages.preSessionCookie(pages.preSession(pre)));
    }

    @GET
    @Path("accept")
    public Response form(@CookieParam(SessionCookies.TOKEN) String token,
            @CookieParam(SessionCookies.PRE_SESSION) String pre) {
        Optional<String> name = invitations.invitee(token, pages.client());
        if (name.isEmpty()) {
            return invalid();
        }
        String preSession = pages.preSession(pre);
        return pages.render("password-reset", AuthView.of("invite", pages.preSessionToken(preSession))
                .withLogin(name.get()), 200, request, AuthPages.preSessionCookie(preSession));
    }

    @POST
    @Path("accept")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response accept(@FormParam("password") String password, @FormParam("repeat") String repeat,
            @FormParam("csrf") String csrf, @CookieParam(SessionCookies.TOKEN) String token,
            @CookieParam(SessionCookies.PRE_SESSION) String pre) {
        if (!pages.validPreSessionToken(pre, csrf)) {
            String preSession = pages.preSession(null);
            return pages.render("password-reset", AuthView.of("invite", pages.preSessionToken(preSession))
                    .withError(AuthPages.FORM_EXPIRED), 400, request, AuthPages.preSessionCookie(preSession));
        }
        AuthView form = AuthView.of("invite", pages.preSessionToken(pre));
        Optional<String> error = invitations.accept(token, password, repeat, pages.client());
        if (error.isEmpty()) {
            return pages.render("password-reset", AuthView.of("done", null)
                    .withNotice("Dein Konto ist eingerichtet. Du kannst dich jetzt anmelden."), 200, request,
                    SessionCookies.clear(SessionCookies.TOKEN));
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

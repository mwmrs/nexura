package de.mwmrs.nexura.app.site;

import de.mwmrs.nexura.app.auth.SessionCookies;
import de.mwmrs.nexura.core.auth.AuthResult;
import de.mwmrs.nexura.core.auth.AuthService;
import de.mwmrs.nexura.core.auth.CurrentSession;
import de.mwmrs.nexura.core.auth.SessionState;
import de.mwmrs.nexura.core.auth.TrustedDevices;
import de.mwmrs.nexura.core.render.QrSvg;
import de.mwmrs.nexura.core.site.SafeRedirect;
import de.mwmrs.nexura.core.view.AuthView;
import jakarta.annotation.security.PermitAll;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.CookieParam;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.NewCookie;
import jakarta.ws.rs.core.Request;
import jakarta.ws.rs.core.Response;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * {@code /login} and its steps (SPEC §8.1, §13): password, second factor, mandatory 2FA setup,
 * mandatory password change. A trusted device ({@link SessionCookies#DEVICE}) skips the second
 * factor. Open to everyone; which step a session may use is decided by its
 * {@link SessionState} ({@code PendingStepFilter}) and by {@link AuthService}.
 */
@Path("login")
@PermitAll
@Produces(MediaType.TEXT_HTML)
public class LoginResource {

    private final AuthService auth;
    private final TrustedDevices devices;
    private final AuthPages pages;

    @Context
    Request request;

    LoginResource(AuthService auth, TrustedDevices devices, AuthPages pages) {
        this.auth = auth;
        this.devices = devices;
        this.pages = pages;
    }

    // --- Password ----------------------------------------------------------------------------

    @GET
    public Response loginForm(@QueryParam("next") String next, @CookieParam(SessionCookies.PRE_SESSION) String pre) {
        Optional<CurrentSession> session = pages.session();
        if (session.isPresent()) {
            return continueWith(session.get().state(), SafeRedirect.of(next));
        }
        String preSession = pages.preSession(pre);
        AuthView view = AuthView.of("password", pages.preSessionToken(preSession)).withNext(SafeRedirect.of(next));
        return pages.render("login", view, 200, request, AuthPages.preSessionCookie(preSession));
    }

    @POST
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response login(@FormParam("login") String login, @FormParam("password") String password,
            @FormParam("next") String next, @FormParam("csrf") String csrf,
            @CookieParam(SessionCookies.PRE_SESSION) String pre, @CookieParam(SessionCookies.DEVICE) String device) {
        String target = SafeRedirect.of(next);
        if (!pages.validPreSessionToken(pre, csrf)) {
            String preSession = pages.preSession(null);
            AuthView view = AuthView.of("password", pages.preSessionToken(preSession)).withNext(target)
                    .withLogin(login).withError(AuthPages.FORM_EXPIRED);
            return pages.render("login", view, 400, request, AuthPages.preSessionCookie(preSession));
        }
        // A new login always starts a new session; an old one of this browser ends.
        pages.session().ifPresent(old -> auth.logout(old, pages.client()));
        AuthResult result = auth.login(login, password, device, pages.client());
        if (result instanceof AuthResult.Ok ok) {
            return continueWith(ok.state(), target, SessionCookies.set(SessionCookies.SESSION, ok.session().token()),
                    SessionCookies.clear(SessionCookies.PRE_SESSION));
        }
        AuthView view = AuthView.of("password", pages.preSessionToken(pre)).withNext(target).withLogin(login)
                .withError(((AuthResult.Failed) result).message());
        return pages.render("login", view, 200, request);
    }

    // --- Second factor -----------------------------------------------------------------------

    @GET
    @Path("2fa")
    public Response secondFactorForm(@QueryParam("next") String next) {
        Optional<CurrentSession> session = pages.session().filter(s -> s.state() == SessionState.PENDING_MFA);
        if (session.isEmpty()) {
            return AuthPages.redirect("/login");
        }
        AuthView view = AuthView.of("2fa", pages.sessionToken(session.get())).withNext(SafeRedirect.of(next))
                .withTrustDays(devices.days());
        return pages.render("login", view, 200, request);
    }

    @POST
    @Path("2fa")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response secondFactor(@FormParam("code") String code, @FormParam("trust") String trust,
            @FormParam("next") String next, @FormParam("csrf") String csrf,
            @CookieParam(SessionCookies.DEVICE) String device) {
        Optional<CurrentSession> session = pages.session().filter(s -> s.state() == SessionState.PENDING_MFA);
        if (session.isEmpty()) {
            return AuthPages.redirect("/login");
        }
        String target = SafeRedirect.of(next);
        AuthView form = AuthView.of("2fa", pages.sessionToken(session.get())).withNext(target)
                .withTrustDays(devices.days());
        if (!pages.validSessionToken(session.get(), csrf)) {
            return pages.render("login", form.withError(AuthPages.FORM_EXPIRED), 400, request);
        }
        AuthResult result = auth.secondFactor(session.get(), code, trust != null, device, pages.client());
        if (result instanceof AuthResult.Ok ok) {
            List<NewCookie> cookies = new ArrayList<>();
            cookies.add(SessionCookies.set(SessionCookies.SESSION, ok.session().token()));
            if (ok.device() != null) {
                cookies.add(SessionCookies.device(ok.device().token(), ok.device().validity()));
            }
            return continueWith(ok.state(), target, cookies.toArray(NewCookie[]::new));
        }
        return pages.render("login", form.withError(((AuthResult.Failed) result).message()), 200, request);
    }

    // --- Mandatory 2FA setup -----------------------------------------------------------------

    @GET
    @Path("2fa-setup")
    public Response setupForm(@QueryParam("next") String next) {
        Optional<CurrentSession> session = pages.session().filter(s -> s.state() == SessionState.PENDING_MFA_SETUP);
        if (session.isEmpty()) {
            return AuthPages.redirect("/login");
        }
        return pages.render("login", setupView(session.get(), SafeRedirect.of(next)), 200, request);
    }

    @POST
    @Path("2fa-setup")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response setup(@FormParam("code") String code, @FormParam("next") String next,
            @FormParam("csrf") String csrf) {
        Optional<CurrentSession> session = pages.session().filter(s -> s.state() == SessionState.PENDING_MFA_SETUP);
        if (session.isEmpty()) {
            return AuthPages.redirect("/login");
        }
        String target = SafeRedirect.of(next);
        if (!pages.validSessionToken(session.get(), csrf)) {
            return pages.render("login", setupView(session.get(), target).withError(AuthPages.FORM_EXPIRED), 400,
                    request);
        }
        AuthResult result = auth.confirmTotpSetup(session.get(), code, pages.client(), false);
        if (result instanceof AuthResult.Ok ok) {
            // Shown exactly once; the link continues with the next step (or the target).
            String continueTo = ok.state() == SessionState.COMPLETE ? target
                    : AuthPages.withNext(ok.state().stepPath(), target);
            AuthView view = AuthView.of("recovery-codes", null).withNext(continueTo)
                    .withRecoveryCodes(ok.recoveryCodes());
            return pages.render("login", view, 200, request,
                    SessionCookies.set(SessionCookies.SESSION, ok.session().token()));
        }
        return pages.render("login", setupView(session.get(), target)
                .withError(((AuthResult.Failed) result).message()), 200, request);
    }

    // --- Mandatory password change -----------------------------------------------------------

    @GET
    @Path("password")
    public Response passwordForm(@QueryParam("next") String next) {
        Optional<CurrentSession> session = pages.session()
                .filter(s -> s.state() == SessionState.PENDING_PASSWORD_CHANGE);
        if (session.isEmpty()) {
            return AuthPages.redirect("/login");
        }
        AuthView view = AuthView.of("password-change", pages.sessionToken(session.get()))
                .withNext(SafeRedirect.of(next));
        return pages.render("login", view, 200, request);
    }

    @POST
    @Path("password")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response changePassword(@FormParam("password") String password, @FormParam("repeat") String repeat,
            @FormParam("next") String next, @FormParam("csrf") String csrf) {
        Optional<CurrentSession> session = pages.session()
                .filter(s -> s.state() == SessionState.PENDING_PASSWORD_CHANGE);
        if (session.isEmpty()) {
            return AuthPages.redirect("/login");
        }
        String target = SafeRedirect.of(next);
        AuthView form = AuthView.of("password-change", pages.sessionToken(session.get())).withNext(target);
        if (!pages.validSessionToken(session.get(), csrf)) {
            return pages.render("login", form.withError(AuthPages.FORM_EXPIRED), 400, request);
        }
        Optional<String> error = auth.changePassword(session.get(), password, repeat, pages.client());
        if (error.isPresent()) {
            return pages.render("login", form.withError(error.get()), 200, request);
        }
        return continueWith(auth.stateOf(session.get()), target);
    }

    private AuthView setupView(CurrentSession session, String next) {
        AuthService.TotpSetup setup = auth.startTotpSetup(session);
        return AuthView.of("2fa-setup", pages.sessionToken(session)).withNext(next)
                .withTotp(setup.secret(), QrSvg.of(setup.uri()));
    }

    /** To the next step of the login, or to the target once the session is complete. */
    private static Response continueWith(SessionState state, String target, NewCookie... cookies) {
        String location = state == SessionState.COMPLETE ? target : AuthPages.withNext(state.stepPath(), target);
        return AuthPages.redirect(location, cookies);
    }
}

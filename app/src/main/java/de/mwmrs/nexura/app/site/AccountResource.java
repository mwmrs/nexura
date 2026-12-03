package de.mwmrs.nexura.app.site;

import de.mwmrs.nexura.app.auth.SessionCookies;
import de.mwmrs.nexura.core.auth.AccountService;
import de.mwmrs.nexura.core.auth.AuthResult;
import de.mwmrs.nexura.core.auth.AuthService;
import de.mwmrs.nexura.core.auth.CurrentSession;
import de.mwmrs.nexura.core.auth.EmailChangeService;
import de.mwmrs.nexura.core.auth.TrustedDevices;
import de.mwmrs.nexura.core.render.QrSvg;
import de.mwmrs.nexura.core.site.SafeRedirect;
import de.mwmrs.nexura.core.view.AuthView;
import io.quarkus.security.Authenticated;
import jakarta.annotation.security.PermitAll;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.CookieParam;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Request;
import jakarta.ws.rs.core.Response;
import java.util.List;
import java.util.Optional;

/**
 * {@code /account} (SPEC §8.1, §13.3): own account, e-mail address, password, 2FA, recovery codes,
 * active sessions and trusted devices. Signed-in users only (anonymous visitors are sent to the login page),
 * except for the confirmation link of a new e-mail address; sensitive actions need a fresh
 * re-authentication ({@code ReauthRequiredException} → {@code /account/reauth}).
 */
@Path("account")
@Authenticated
@Produces(MediaType.TEXT_HTML)
public class AccountResource {

    private final AuthService auth;
    private final AccountService accounts;
    private final EmailChangeService emailChanges;
    private final AuthPages pages;

    @Context
    Request request;

    /** The browser's trusted device token, to mark (and keep) the current device. */
    @CookieParam(SessionCookies.DEVICE)
    String device;

    AccountResource(AuthService auth, AccountService accounts, EmailChangeService emailChanges, AuthPages pages) {
        this.auth = auth;
        this.accounts = accounts;
        this.emailChanges = emailChanges;
        this.pages = pages;
    }

    @GET
    public Response overview() {
        return overview(null, null, 200);
    }

    // --- Re-authentication -------------------------------------------------------------------

    @GET
    @Path("reauth")
    public Response reauthForm(@QueryParam("next") String next) {
        CurrentSession session = session();
        return pages.render("account", reauthView(session, SafeRedirect.of(next)), 200, request);
    }

    @POST
    @Path("reauth")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response reauth(@FormParam("password") String password, @FormParam("code") String code,
            @FormParam("next") String next, @FormParam("csrf") String csrf) {
        CurrentSession session = session();
        String target = SafeRedirect.of(next);
        if (!pages.validSessionToken(session, csrf)) {
            return pages.render("account", reauthView(session, target).withError(AuthPages.FORM_EXPIRED), 400, request);
        }
        if (!auth.reauthenticate(session, password, code, pages.client())) {
            return pages.render("account", reauthView(session, target).withError(AuthService.LOGIN_FAILED), 200,
                    request);
        }
        return AuthPages.redirect(target);
    }

    // --- Password ----------------------------------------------------------------------------

    @POST
    @Path("password")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response changePassword(@FormParam("password") String password, @FormParam("repeat") String repeat,
            @FormParam("csrf") String csrf) {
        CurrentSession session = session();
        if (!pages.validSessionToken(session, csrf)) {
            return overview(AuthPages.FORM_EXPIRED, null, 400);
        }
        Optional<String> error = auth.changePassword(session, password, repeat, pages.client());
        return error.map(e -> overview(e, null, 200))
                .orElseGet(() -> overview(null, "Das Passwort wurde geändert. Alle anderen Sitzungen wurden beendet.",
                        200));
    }

    // --- E-mail address ----------------------------------------------------------------------

    @POST
    @Path("email")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response requestEmailChange(@FormParam("email") String email, @FormParam("csrf") String csrf) {
        CurrentSession session = session();
        if (!pages.validSessionToken(session, csrf)) {
            return overview(AuthPages.FORM_EXPIRED, null, 400);
        }
        return emailChanges.request(session, email, pages.client())
                .map(e -> overview(e, null, 200))
                .orElseGet(() -> overview(null, "Wir haben dir einen Link an die neue Adresse geschickt. Erst wenn du "
                        + "ihn öffnest und bestätigst, gilt die neue Adresse.", 200));
    }

    /**
     * The link from the e-mail. It works without being signed in (opened from a webmail, the
     * strict session cookie is not sent) and changes nothing by itself, because mail scanners
     * open links; the token moves into a cookie and the next page asks for confirmation.
     */
    @GET
    @PermitAll
    @Path("email/{token: [A-Za-z0-9_-]{22,64}}")
    public Response emailFromMail(@PathParam("token") String token,
            @CookieParam(SessionCookies.PRE_SESSION) String pre) {
        return AuthPages.redirect("/account/email/confirm", SessionCookies.token(token, EmailChangeService.VALIDITY),
                AuthPages.preSessionCookie(pages.preSession(pre)));
    }

    @GET
    @PermitAll
    @Path("email/confirm")
    public Response emailConfirmForm(@CookieParam(SessionCookies.TOKEN) String token,
            @CookieParam(SessionCookies.PRE_SESSION) String pre) {
        if (!emailChanges.valid(token, pages.client())) {
            return emailInvalid();
        }
        String preSession = pages.preSession(pre);
        return pages.render("account", AuthView.of("email-confirm", pages.preSessionToken(preSession)), 200, request,
                AuthPages.preSessionCookie(preSession));
    }

    @POST
    @PermitAll
    @Path("email/confirm")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response confirmEmail(@FormParam("csrf") String csrf, @CookieParam(SessionCookies.TOKEN) String token,
            @CookieParam(SessionCookies.PRE_SESSION) String pre) {
        if (!pages.validPreSessionToken(pre, csrf)) {
            String preSession = pages.preSession(null);
            return pages.render("account", AuthView.of("email-confirm", pages.preSessionToken(preSession))
                    .withError(AuthPages.FORM_EXPIRED), 400, request, AuthPages.preSessionCookie(preSession));
        }
        return switch (emailChanges.confirm(token, pages.client())) {
            case CHANGED -> pages.render("account", AuthView.of("email-done", null)
                    .withNotice("Die neue E-Mail-Adresse gilt ab sofort."), 200, request,
                    SessionCookies.clear(SessionCookies.TOKEN));
            case TAKEN -> pages.render("account", AuthView.of("email-invalid", null).withError(
                    "Diese Adresse wird inzwischen von einem anderen Konto verwendet und wurde nicht übernommen."),
                    409, request, SessionCookies.clear(SessionCookies.TOKEN));
            case INVALID -> emailInvalid();
        };
    }

    private Response emailInvalid() {
        return pages.render("account", AuthView.of("email-invalid", null), 410, request,
                SessionCookies.clear(SessionCookies.TOKEN));
    }

    // --- Two-factor authentication -----------------------------------------------------------

    @GET
    @Path("2fa")
    public Response setupForm() {
        CurrentSession session = session();
        auth.requireFreshReauth(session);
        return pages.render("account", setupView(session), 200, request);
    }

    @POST
    @Path("2fa")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response setup(@FormParam("code") String code, @FormParam("csrf") String csrf) {
        CurrentSession session = session();
        if (!pages.validSessionToken(session, csrf)) {
            return pages.render("account", setupView(session).withError(AuthPages.FORM_EXPIRED), 400, request);
        }
        AuthResult result = auth.confirmTotpSetup(session, code, pages.client(), session.totpEnabled());
        if (result instanceof AuthResult.Ok ok) {
            AuthView view = AuthView.of("recovery-codes", null).withNext("/account")
                    .withRecoveryCodes(ok.recoveryCodes());
            return pages.render("account", view, 200, request,
                    SessionCookies.set(SessionCookies.SESSION, ok.session().token()));
        }
        return pages.render("account", setupView(session).withError(((AuthResult.Failed) result).message()), 200,
                request);
    }

    @POST
    @Path("2fa/disable")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response disable(@FormParam("csrf") String csrf) {
        CurrentSession session = session();
        if (!pages.validSessionToken(session, csrf)) {
            return overview(AuthPages.FORM_EXPIRED, null, 400);
        }
        return auth.disableTotp(session, pages.client())
                ? overview(null, "Die Zwei-Faktor-Authentifizierung ist ausgeschaltet.", 200)
                : overview("Für diese Rolle ist die Zwei-Faktor-Authentifizierung Pflicht.", null, 200);
    }

    @POST
    @Path("recovery-codes")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response regenerateCodes(@FormParam("csrf") String csrf) {
        CurrentSession session = session();
        if (!pages.validSessionToken(session, csrf) || !session.totpEnabled()) {
            return overview(AuthPages.FORM_EXPIRED, null, 400);
        }
        List<String> codes = auth.regenerateRecoveryCodes(session, pages.client());
        AuthView view = AuthView.of("recovery-codes", null).withNext("/account").withRecoveryCodes(codes);
        return pages.render("account", view, 200, request);
    }

    // --- Sessions ----------------------------------------------------------------------------

    @POST
    @Path("sessions/revoke")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response revoke(@FormParam("id") String id, @FormParam("csrf") String csrf) {
        CurrentSession session = session();
        if (!pages.validSessionToken(session, csrf)) {
            return overview(AuthPages.FORM_EXPIRED, null, 400);
        }
        if (session.idHash().equals(id)) {
            auth.logout(session, pages.client());
            return AuthPages.redirect("/", SessionCookies.clear(SessionCookies.SESSION));
        }
        return accounts.revokeSession(session, id, pages.client())
                ? overview(null, "Die Sitzung wurde beendet.", 200)
                : overview(null, null, 200);
    }

    @POST
    @Path("sessions/revoke-others")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response revokeOthers(@FormParam("csrf") String csrf) {
        CurrentSession session = session();
        if (!pages.validSessionToken(session, csrf)) {
            return overview(AuthPages.FORM_EXPIRED, null, 400);
        }
        AccountService.Revoked revoked = accounts.revokeOtherSessions(session, device, pages.client());
        String notice = revoked.sessions() == 1 ? "Eine andere Sitzung wurde beendet."
                : revoked.sessions() + " andere Sitzungen wurden beendet.";
        if (revoked.devices() > 0) {
            notice += " Andere Geräte fragen bei der nächsten Anmeldung wieder nach dem Code.";
        }
        return overview(null, notice, 200);
    }

    // --- Trusted devices ---------------------------------------------------------------------

    @POST
    @Path("devices/revoke")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response revokeDevice(@FormParam("id") String id, @FormParam("csrf") String csrf) {
        CurrentSession session = session();
        if (!pages.validSessionToken(session, csrf)) {
            return overview(AuthPages.FORM_EXPIRED, null, 400);
        }
        if (!accounts.revokeDevice(session, id, pages.client())) {
            return overview(null, null, 200);
        }
        Response response = overview(null, "Das Gerät fragt bei der nächsten Anmeldung wieder nach dem Code.", 200);
        return id.equals(TrustedDevices.idHash(device)) ? withClearedDevice(response) : response;
    }

    @POST
    @Path("devices/revoke-all")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response revokeAllDevices(@FormParam("csrf") String csrf) {
        CurrentSession session = session();
        if (!pages.validSessionToken(session, csrf)) {
            return overview(AuthPages.FORM_EXPIRED, null, 400);
        }
        accounts.revokeAllDevices(session, pages.client());
        return withClearedDevice(overview(null,
                "Alle Geräte fragen bei der nächsten Anmeldung wieder nach dem Code.", 200));
    }

    private static Response withClearedDevice(Response response) {
        return Response.fromResponse(response).cookie(SessionCookies.clear(SessionCookies.DEVICE)).build();
    }

    // -----------------------------------------------------------------------------------------

    private Response overview(String error, String notice, int status) {
        CurrentSession session = session();
        AccountService.Overview overview = accounts.overview(session, device);
        AuthView view = AuthView.of("overview", pages.sessionToken(session))
                .withAccount(overview.account(), overview.sessions())
                .withDevices(overview.devices())
                .withError(error)
                .withNotice(notice);
        return pages.render("account", view, status, request);
    }

    private AuthView reauthView(CurrentSession session, String next) {
        AccountService.Overview overview = accounts.overview(session, device);
        return AuthView.of("reauth", pages.sessionToken(session)).withNext(next)
                .withAccount(overview.account(), List.of());
    }

    private AuthView setupView(CurrentSession session) {
        AuthService.TotpSetup setup = auth.startTotpSetup(session);
        return AuthView.of("2fa-setup", pages.sessionToken(session)).withNext("/account")
                .withTotp(setup.secret(), QrSvg.of(setup.uri()));
    }

    /** Complete session of this request (guaranteed by {@code @Authenticated}). */
    private CurrentSession session() {
        return pages.session().orElseThrow(() -> new IllegalStateException("no session"));
    }
}

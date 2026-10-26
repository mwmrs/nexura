package de.mwmrs.nexura.app.site;

import de.mwmrs.nexura.app.auth.SessionCookies;
import de.mwmrs.nexura.core.auth.AccountService;
import de.mwmrs.nexura.core.auth.AuthResult;
import de.mwmrs.nexura.core.auth.AuthService;
import de.mwmrs.nexura.core.auth.CurrentSession;
import de.mwmrs.nexura.core.render.QrSvg;
import de.mwmrs.nexura.core.site.SafeRedirect;
import de.mwmrs.nexura.core.view.AuthView;
import io.quarkus.security.Authenticated;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Request;
import jakarta.ws.rs.core.Response;
import java.util.List;
import java.util.Optional;

/**
 * {@code /account} (SPEC §8.1, §13.3): own account, password, 2FA, recovery codes and active
 * sessions. Signed-in users only (anonymous visitors are sent to the login page); sensitive
 * actions need a fresh re-authentication ({@code ReauthRequiredException} → {@code /account/reauth}).
 */
@Path("account")
@Authenticated
@Produces(MediaType.TEXT_HTML)
public class AccountResource {

    private final AuthService auth;
    private final AccountService accounts;
    private final AuthPages pages;

    @Context
    Request request;

    AccountResource(AuthService auth, AccountService accounts, AuthPages pages) {
        this.auth = auth;
        this.accounts = accounts;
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
        int count = accounts.revokeOtherSessions(session, pages.client());
        return overview(null, count == 1 ? "Eine andere Sitzung wurde beendet."
                : count + " andere Sitzungen wurden beendet.", 200);
    }

    // -----------------------------------------------------------------------------------------

    private Response overview(String error, String notice, int status) {
        CurrentSession session = session();
        AccountService.Overview overview = accounts.overview(session);
        AuthView view = AuthView.of("overview", pages.sessionToken(session))
                .withAccount(overview.account(), overview.sessions())
                .withError(error)
                .withNotice(notice);
        return pages.render("account", view, status, request);
    }

    private AuthView reauthView(CurrentSession session, String next) {
        AccountService.Overview overview = accounts.overview(session);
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

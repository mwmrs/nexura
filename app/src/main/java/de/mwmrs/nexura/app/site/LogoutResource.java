package de.mwmrs.nexura.app.site;

import de.mwmrs.nexura.app.auth.SessionCookies;
import de.mwmrs.nexura.core.auth.AuthService;
import de.mwmrs.nexura.core.auth.CurrentSession;
import jakarta.annotation.security.PermitAll;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.util.Optional;

/** {@code POST /logout}: ends the session of this browser (also a pending one) and clears the cookie. */
@Path("logout")
@PermitAll
public class LogoutResource {

    private final AuthService auth;
    private final AuthPages pages;

    LogoutResource(AuthService auth, AuthPages pages) {
        this.auth = auth;
        this.pages = pages;
    }

    @POST
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response logout(@FormParam("csrf") String csrf) {
        Optional<CurrentSession> session = pages.session();
        if (session.isPresent()) {
            if (!pages.validSessionToken(session.get(), csrf)) {
                return Response.status(403).header("Cache-Control", SiteResponses.NO_STORE).build();
            }
            auth.logout(session.get(), pages.client());
        }
        return Response.fromResponse(AuthPages.redirect("/", SessionCookies.clear(SessionCookies.SESSION)))
                .header("Clear-Site-Data", SessionCookies.CLEAR_SITE_DATA)
                .build();
    }
}

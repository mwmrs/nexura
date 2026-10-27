package de.mwmrs.nexura.app.site;

import de.mwmrs.nexura.core.auth.ReauthRequiredException;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

/** Sensitive account actions without a fresh confirmation go to the re-authentication page first. */
@Provider
public class ReauthRequiredMapper implements ExceptionMapper<ReauthRequiredException> {

    @Override
    public Response toResponse(ReauthRequiredException exception) {
        return AuthPages.redirect("/account/reauth?next=%2Faccount");
    }
}

package de.mwmrs.nexura.app.api;

import de.mwmrs.nexura.core.admin.SiteIcon;
import de.mwmrs.nexura.core.admin.SiteIconManager;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/** The icon of the website (SPEC §14, §15 Design), independent of the theme. Admins only. */
@Path("/api/v1/site-icon")
@RolesAllowed("admin")
@Produces(MediaType.APPLICATION_JSON)
public class SiteIconApi {

    private final SiteIconManager icons;
    private final Caller caller;

    SiteIconApi(SiteIconManager icons, Caller caller) {
        this.icons = icons;
        this.caller = caller;
    }

    @GET
    public SiteIcon get() {
        return icons.get(caller.session());
    }

    /** Sets the icon ({@code mediaId} null removes it); 422 unless it is a public, square PNG or JPEG. */
    @Consumes(MediaType.APPLICATION_JSON)
    @PUT
    public SiteIcon update(SiteIcon input) {
        return icons.update(caller.session(), ApiParams.required(input).mediaId(), caller.client());
    }
}

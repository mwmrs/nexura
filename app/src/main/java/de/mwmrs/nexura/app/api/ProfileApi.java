package de.mwmrs.nexura.app.api;

import de.mwmrs.nexura.core.admin.ProfilePhoto;
import de.mwmrs.nexura.core.admin.UserManager;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/**
 * The own profile of staff members (SPEC §15): the author photo, a public image from the media
 * library (SPEC §5.1). No re-authentication: the photo has no effect on access.
 */
@Path("/api/v1/profile")
@RolesAllowed({"admin", "editor", "author", "contributor"})
@Produces(MediaType.APPLICATION_JSON)
public class ProfileApi {

    private final UserManager users;
    private final Caller caller;

    ProfileApi(UserManager users, Caller caller) {
        this.users = users;
        this.caller = caller;
    }

    @GET
    @Path("photo")
    public ProfilePhoto photo() {
        return users.ownPhoto(caller.session());
    }

    /** Sets the photo ({@code mediaId} null removes it); 422 unless it is a public image in the library. */
    @Consumes(MediaType.APPLICATION_JSON)
    @PUT
    @Path("photo")
    public ProfilePhoto updatePhoto(ProfilePhoto input) {
        return users.updateOwnPhoto(caller.session(), ApiParams.required(input).mediaId());
    }
}

package de.mwmrs.nexura.plugins.comments;

import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

/**
 * Moderation API for the plugin's admin page (SPEC §9, §14). Only maps HTTP; the rules are in
 * {@link CommentModeration}. A status change has no {@code If-Match}: it is idempotent, the last
 * one wins.
 */
@Path(Comments.MODERATION)
@RolesAllowed({"admin", "editor", "author"})
@Produces(MediaType.APPLICATION_JSON)
public class CommentModerationResource {

    private final CommentModeration moderation;

    CommentModerationResource(CommentModeration moderation) {
        this.moderation = moderation;
    }

    @GET
    public CommentModeration.CommentPage list(@QueryParam("status") @DefaultValue("pending") String status,
            @QueryParam("page") @DefaultValue("1") int page) {
        return moderation.list(status, page);
    }

    @PUT
    @Path("{id}")
    @Consumes(MediaType.APPLICATION_JSON)
    public CommentModeration.CommentItem moderate(@PathParam("id") long id,
            CommentModeration.CommentStatusInput input) {
        return moderation.moderate(id, input);
    }

    @DELETE
    @Path("{id}")
    public void delete(@PathParam("id") long id) {
        moderation.delete(id);
    }
}

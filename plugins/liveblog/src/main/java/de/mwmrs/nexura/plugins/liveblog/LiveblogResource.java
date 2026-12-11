package de.mwmrs.nexura.plugins.liveblog;

import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.util.List;
import org.jboss.resteasy.reactive.ResponseStatus;

/**
 * Posting API for the plugin's admin page and for API tokens, e.g. from n8n (SPEC §12, §13.6).
 * Only maps HTTP; the rules are in {@link LiveblogService}. Changes have no {@code If-Match}: an
 * entry belongs to one moment of reporting, and the last correction wins.
 */
@Path(Liveblog.API)
@RolesAllowed({"admin", "editor", "author", "contributor"})
@Produces(MediaType.APPLICATION_JSON)
public class LiveblogResource {

    private final LiveblogService service;

    LiveblogResource(LiveblogService service) {
        this.service = service;
    }

    @GET
    public List<LiveblogService.BlogSummary> list() {
        return service.list();
    }

    @GET
    @Path("{contentId}")
    public LiveblogService.BlogDetail detail(@PathParam("contentId") long contentId) {
        return service.detail(contentId);
    }

    @POST
    @Path("{contentId}/entries")
    @Consumes(MediaType.APPLICATION_JSON)
    @ResponseStatus(201)
    public LiveblogService.EntryItem create(@PathParam("contentId") long contentId,
            LiveblogService.EntryInput input) {
        return service.create(contentId, input);
    }

    @PUT
    @Path("{contentId}/entries/{entryId}")
    @Consumes(MediaType.APPLICATION_JSON)
    public LiveblogService.EntryItem update(@PathParam("contentId") long contentId,
            @PathParam("entryId") long entryId, LiveblogService.EntryInput input) {
        return service.update(contentId, entryId, input);
    }

    @DELETE
    @Path("{contentId}/entries/{entryId}")
    public void delete(@PathParam("contentId") long contentId, @PathParam("entryId") long entryId) {
        service.delete(contentId, entryId);
    }

    @PUT
    @Path("{contentId}/closed")
    @Consumes(MediaType.APPLICATION_JSON)
    public LiveblogService.BlogDetail setClosed(@PathParam("contentId") long contentId,
            LiveblogService.ClosedInput input) {
        return service.setClosed(contentId, input);
    }
}

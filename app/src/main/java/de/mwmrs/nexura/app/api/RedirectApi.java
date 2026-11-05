package de.mwmrs.nexura.app.api;

import de.mwmrs.nexura.core.admin.RedirectDetail;
import de.mwmrs.nexura.core.admin.RedirectInput;
import de.mwmrs.nexura.core.admin.RedirectList;
import de.mwmrs.nexura.core.admin.RedirectManager;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import java.net.URI;
import org.jboss.resteasy.reactive.RestResponse;

/**
 * Redirects (SPEC §14), managed by editors and admins. Changes need the current version as
 * {@code If-Match}.
 */
@Path("/api/v1/redirects")
@RolesAllowed({"admin", "editor"})
@Produces(MediaType.APPLICATION_JSON)
public class RedirectApi {

    private final RedirectManager redirects;
    private final Caller caller;

    RedirectApi(RedirectManager redirects, Caller caller) {
        this.redirects = redirects;
        this.caller = caller;
    }

    @GET
    public RedirectList list(@QueryParam("q") String search, @QueryParam("page") @DefaultValue("1") int page,
            @QueryParam("size") @DefaultValue("50") int size) {
        return redirects.list(caller.viewer(), search, page, size);
    }

    @Consumes(MediaType.APPLICATION_JSON)
    @POST
    public RestResponse<RedirectDetail> create(RedirectInput input) {
        RedirectDetail created = redirects.create(caller.viewer(), ApiParams.required(input));
        return RestResponse.ResponseBuilder.<RedirectDetail>created(URI.create("/api/v1/redirects/" + created.id()))
                .entity(created)
                .tag(ApiParams.tag(created.version()))
                .build();
    }

    @GET
    @Path("{id}")
    public RestResponse<RedirectDetail> get(@PathParam("id") long id) {
        RedirectDetail redirect = redirects.get(caller.viewer(), id);
        return ApiParams.withTag(redirect, redirect.version());
    }

    @Consumes(MediaType.APPLICATION_JSON)
    @PUT
    @Path("{id}")
    public RestResponse<RedirectDetail> update(@PathParam("id") long id,
            @HeaderParam(HttpHeaders.IF_MATCH) String ifMatch, RedirectInput input) {
        RedirectDetail redirect = redirects.update(caller.viewer(), id, ApiParams.version(ifMatch),
                ApiParams.required(input));
        return ApiParams.withTag(redirect, redirect.version());
    }

    @DELETE
    @Path("{id}")
    public void delete(@PathParam("id") long id, @HeaderParam(HttpHeaders.IF_MATCH) String ifMatch) {
        redirects.delete(caller.viewer(), id, ApiParams.version(ifMatch));
    }
}

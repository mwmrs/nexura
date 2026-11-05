package de.mwmrs.nexura.app.api;

import de.mwmrs.nexura.core.admin.MenuDetail;
import de.mwmrs.nexura.core.admin.MenuInput;
import de.mwmrs.nexura.core.admin.MenuList;
import de.mwmrs.nexura.core.admin.MenuManager;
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
 * Menus (SPEC §14), managed by editors and admins. A menu is saved as a whole, with all items;
 * changes need the current version as {@code If-Match}.
 */
@Path("/api/v1/menus")
@RolesAllowed({"admin", "editor"})
@Produces(MediaType.APPLICATION_JSON)
public class MenuApi {

    private final MenuManager menus;
    private final Caller caller;

    MenuApi(MenuManager menus, Caller caller) {
        this.menus = menus;
        this.caller = caller;
    }

    @GET
    public MenuList list(@QueryParam("page") @DefaultValue("1") int page,
            @QueryParam("size") @DefaultValue("50") int size) {
        return menus.list(caller.viewer(), page, size);
    }

    @Consumes(MediaType.APPLICATION_JSON)
    @POST
    public RestResponse<MenuDetail> create(MenuInput input) {
        MenuDetail created = menus.create(caller.viewer(), ApiParams.required(input));
        return RestResponse.ResponseBuilder.<MenuDetail>created(URI.create("/api/v1/menus/" + created.id()))
                .entity(created)
                .tag(ApiParams.tag(created.version()))
                .build();
    }

    @GET
    @Path("{id}")
    public RestResponse<MenuDetail> get(@PathParam("id") long id) {
        MenuDetail menu = menus.get(caller.viewer(), id);
        return ApiParams.withTag(menu, menu.version());
    }

    /** Replaces name, location and all items. */
    @Consumes(MediaType.APPLICATION_JSON)
    @PUT
    @Path("{id}")
    public RestResponse<MenuDetail> update(@PathParam("id") long id,
            @HeaderParam(HttpHeaders.IF_MATCH) String ifMatch, MenuInput input) {
        MenuDetail menu = menus.update(caller.viewer(), id, ApiParams.version(ifMatch),
                ApiParams.required(input));
        return ApiParams.withTag(menu, menu.version());
    }

    @DELETE
    @Path("{id}")
    public void delete(@PathParam("id") long id, @HeaderParam(HttpHeaders.IF_MATCH) String ifMatch) {
        menus.delete(caller.viewer(), id, ApiParams.version(ifMatch));
    }
}

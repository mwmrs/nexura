package de.mwmrs.nexura.app.api;

import de.mwmrs.nexura.core.admin.GroupDetail;
import de.mwmrs.nexura.core.admin.GroupInput;
import de.mwmrs.nexura.core.admin.GroupList;
import de.mwmrs.nexura.core.admin.GroupManager;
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
 * Groups with their members (SPEC §5.1, §15), admins only. Changes need a fresh
 * re-authentication like the user management, and the current version as {@code If-Match}.
 */
@Path("/api/v1/groups")
@RolesAllowed("admin")
@Produces(MediaType.APPLICATION_JSON)
public class GroupApi {

    private final GroupManager groups;
    private final Caller caller;

    GroupApi(GroupManager groups, Caller caller) {
        this.groups = groups;
        this.caller = caller;
    }

    @GET
    public GroupList list(@QueryParam("q") String search, @QueryParam("page") @DefaultValue("1") int page,
            @QueryParam("size") @DefaultValue("20") int size) {
        return groups.list(caller.session(), search, page, size);
    }

    @Consumes(MediaType.APPLICATION_JSON)
    @POST
    public RestResponse<GroupDetail> create(GroupInput input) {
        GroupDetail created = groups.create(caller.session(), ApiParams.required(input), caller.client());
        return RestResponse.ResponseBuilder.<GroupDetail>created(URI.create("/api/v1/groups/" + created.id()))
                .entity(created)
                .tag(ApiParams.tag(created.version()))
                .build();
    }

    @GET
    @Path("{id}")
    public RestResponse<GroupDetail> get(@PathParam("id") long id) {
        GroupDetail group = groups.get(caller.session(), id);
        return ApiParams.withTag(group, group.version());
    }

    /** Replaces name, description and all members. */
    @Consumes(MediaType.APPLICATION_JSON)
    @PUT
    @Path("{id}")
    public RestResponse<GroupDetail> update(@PathParam("id") long id,
            @HeaderParam(HttpHeaders.IF_MATCH) String ifMatch, GroupInput input) {
        GroupDetail group = groups.update(caller.session(), id, ApiParams.version(ifMatch),
                ApiParams.required(input), caller.client());
        return ApiParams.withTag(group, group.version());
    }

    /** Deletes the group with its memberships and ACL entries. */
    @DELETE
    @Path("{id}")
    public void delete(@PathParam("id") long id, @HeaderParam(HttpHeaders.IF_MATCH) String ifMatch) {
        groups.delete(caller.session(), id, ApiParams.version(ifMatch), caller.client());
    }
}

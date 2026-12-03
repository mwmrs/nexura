package de.mwmrs.nexura.app.api;

import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.admin.ApiTokenCreated;
import de.mwmrs.nexura.core.admin.ApiTokenInput;
import de.mwmrs.nexura.core.admin.ApiTokenList;
import de.mwmrs.nexura.core.admin.InviteInput;
import de.mwmrs.nexura.core.admin.UserDetail;
import de.mwmrs.nexura.core.admin.UserInput;
import de.mwmrs.nexura.core.admin.UserList;
import de.mwmrs.nexura.core.admin.UserManager;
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
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.jboss.resteasy.reactive.RestResponse;

/**
 * User management (SPEC §13.1, §15), admins only. Every change needs a fresh re-authentication:
 * without one the API answers 403 with the problem type {@code urn:nexura:problem:reauth-required},
 * and the admin sends the browser to {@code /account/reauth?next=/admin/…}. Changing and deleting
 * need the current version as {@code If-Match}; the other actions return the new version.
 */
@Path("/api/v1/users")
@RolesAllowed("admin")
@Produces(MediaType.APPLICATION_JSON)
public class UserApi {

    private final UserManager users;
    private final Caller caller;

    UserApi(UserManager users, Caller caller) {
        this.users = users;
        this.caller = caller;
    }

    @GET
    public UserList list(
            @QueryParam("q") String search,
            @QueryParam("role") @Parameter(schema = @Schema(type = SchemaType.STRING,
                    enumeration = {"admin", "editor", "author", "contributor", "member"})) String role,
            @QueryParam("active") Boolean active,
            @QueryParam("page") @DefaultValue("1") int page,
            @QueryParam("size") @DefaultValue("20") int size) {
        return users.list(caller.session(), search, ApiParams.parse(Role.class, role, "role"), active, page, size);
    }

    /** Creates an account without password and invites it by e-mail (link valid for 48 hours). */
    @Consumes(MediaType.APPLICATION_JSON)
    @POST
    public RestResponse<UserDetail> invite(InviteInput input) {
        UserDetail created = users.invite(caller.session(), ApiParams.required(input), caller.client());
        return RestResponse.ResponseBuilder.<UserDetail>created(URI.create("/api/v1/users/" + created.user().id()))
                .entity(created)
                .tag(ApiParams.tag(created.user().version()))
                .build();
    }

    @GET
    @Path("{id}")
    public RestResponse<UserDetail> get(@PathParam("id") long id) {
        return withTag(users.get(caller.session(), id));
    }

    /** Replaces username, e-mail, display name, slug, role and state; own role and state stay. */
    @Consumes(MediaType.APPLICATION_JSON)
    @PUT
    @Path("{id}")
    public RestResponse<UserDetail> update(@PathParam("id") long id,
            @HeaderParam(HttpHeaders.IF_MATCH) String ifMatch, UserInput input) {
        return withTag(users.update(caller.session(), id, ApiParams.version(ifMatch), ApiParams.required(input),
                caller.client()));
    }

    /** Deletes the account; its content moves to {@code reassignTo}, which is required if there is any. */
    @DELETE
    @Path("{id}")
    public void delete(@PathParam("id") long id, @HeaderParam(HttpHeaders.IF_MATCH) String ifMatch,
            @QueryParam("reassignTo") Long reassignTo) {
        users.delete(caller.session(), id, ApiParams.version(ifMatch), reassignTo, caller.client());
    }

    /** Sends a new invitation to an account without password. */
    @POST
    @Path("{id}/invitation")
    public RestResponse<UserDetail> resendInvitation(@PathParam("id") long id) {
        return withTag(users.resendInvitation(caller.session(), id));
    }

    /** Lifts a temporary lock after failed logins. */
    @POST
    @Path("{id}/unlock")
    public RestResponse<UserDetail> unlock(@PathParam("id") long id) {
        return withTag(users.unlock(caller.session(), id, caller.client()));
    }

    /** Ends all sessions of the user (for the own account all but the current one). */
    @DELETE
    @Path("{id}/sessions")
    public RestResponse<UserDetail> revokeSessions(@PathParam("id") long id) {
        return withTag(users.revokeSessions(caller.session(), id, caller.client()));
    }

    /** Removes the second factor and the recovery codes; staff set up 2FA again at the next login. */
    @DELETE
    @Path("{id}/totp")
    public RestResponse<UserDetail> resetTotp(@PathParam("id") long id) {
        return withTag(users.resetTotp(caller.session(), id, caller.client()));
    }

    /** The user's API tokens that have not expired (SPEC §13.6), without their secrets. */
    @GET
    @Path("{id}/api-tokens")
    public ApiTokenList apiTokens(@PathParam("id") long id) {
        return users.apiTokens(caller.session(), id);
    }

    /** Issues an API token for an active author or contributor; the secret is in this answer only. */
    @POST
    @Path("{id}/api-tokens")
    @Consumes(MediaType.APPLICATION_JSON)
    public RestResponse<ApiTokenCreated> issueApiToken(@PathParam("id") long id, ApiTokenInput input) {
        return RestResponse.status(RestResponse.Status.CREATED,
                users.issueApiToken(caller.session(), id, ApiParams.required(input), caller.client()));
    }

    /** Revokes one API token of the user. */
    @DELETE
    @Path("{id}/api-tokens/{tokenId}")
    public void revokeApiToken(@PathParam("id") long id, @PathParam("tokenId") long tokenId) {
        users.revokeApiToken(caller.session(), id, tokenId, caller.client());
    }

    private static RestResponse<UserDetail> withTag(UserDetail detail) {
        return ApiParams.withTag(detail, detail.user().version());
    }
}

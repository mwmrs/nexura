package de.mwmrs.nexura.app.api;

import de.mwmrs.nexura.core.admin.Principal;
import de.mwmrs.nexura.core.admin.PrincipalDirectory;
import de.mwmrs.nexura.core.content.ContentAcl.PrincipalType;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import java.util.List;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;

/**
 * Users and groups for the ACL dialog and the author filter (SPEC §14), for everyone in the admin.
 * Only display names and group names; account details stay in {@code /api/v1/users}.
 */
@Path("/api/v1/principals")
@RolesAllowed({"admin", "editor", "author", "contributor"})
@Produces(MediaType.APPLICATION_JSON)
public class PrincipalApi {

    private final PrincipalDirectory directory;
    private final Caller caller;

    PrincipalApi(PrincipalDirectory directory, Caller caller) {
        this.directory = directory;
        this.caller = caller;
    }

    /** Up to 20 users and 20 groups whose name contains {@code q}, users first. */
    @GET
    public List<Principal> search(@QueryParam("q") String search,
            @QueryParam("type") @Parameter(schema = @Schema(type = SchemaType.STRING,
                    enumeration = {"user", "group"})) String type) {
        return directory.search(caller.viewer(), search, ApiParams.parse(PrincipalType.class, type, "type"));
    }
}

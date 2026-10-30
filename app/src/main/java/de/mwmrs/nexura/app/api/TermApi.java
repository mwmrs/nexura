package de.mwmrs.nexura.app.api;

import de.mwmrs.nexura.core.admin.TermDetail;
import de.mwmrs.nexura.core.admin.TermInput;
import de.mwmrs.nexura.core.admin.TermList;
import de.mwmrs.nexura.core.admin.TermManager;
import de.mwmrs.nexura.core.term.Taxonomy;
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
 * Categories and tags (SPEC §14). Everyone in the admin reads them; editors and admins manage
 * them (SPEC §6.1). Changes need the current version as {@code If-Match}.
 */
@Path("/api/v1/terms")
@RolesAllowed({"admin", "editor", "author", "contributor"})
@Produces(MediaType.APPLICATION_JSON)
public class TermApi {

    private final TermManager terms;
    private final Caller caller;

    TermApi(TermManager terms, Caller caller) {
        this.terms = terms;
        this.caller = caller;
    }

    @GET
    public TermList list(
            @QueryParam("taxonomy") @Parameter(schema = @Schema(type = SchemaType.STRING,
                    enumeration = {"category", "tag"})) String taxonomy,
            @QueryParam("q") String search,
            @QueryParam("page") @DefaultValue("1") int page,
            @QueryParam("size") @DefaultValue("50") int size) {
        return terms.list(caller.viewer(), ApiParams.parse(Taxonomy.class, taxonomy, "taxonomy"), search, page, size);
    }

    @RolesAllowed({"admin", "editor"})
    @Consumes(MediaType.APPLICATION_JSON)
    @POST
    public RestResponse<TermDetail> create(TermInput input) {
        TermDetail created = terms.create(caller.viewer(), ApiParams.required(input));
        return RestResponse.ResponseBuilder.<TermDetail>created(URI.create("/api/v1/terms/" + created.id()))
                .entity(created)
                .tag(ApiParams.tag(created.version()))
                .build();
    }

    @GET
    @Path("{id}")
    public RestResponse<TermDetail> get(@PathParam("id") long id) {
        TermDetail term = terms.get(caller.viewer(), id);
        return ApiParams.withTag(term, term.version());
    }

    @RolesAllowed({"admin", "editor"})
    @Consumes(MediaType.APPLICATION_JSON)
    @PUT
    @Path("{id}")
    public RestResponse<TermDetail> update(@PathParam("id") long id,
            @HeaderParam(HttpHeaders.IF_MATCH) String ifMatch, TermInput input) {
        TermDetail term = terms.update(caller.viewer(), id, ApiParams.version(ifMatch), ApiParams.required(input));
        return ApiParams.withTag(term, term.version());
    }

    /** Deletes the term and its assignments; sub-categories move up one level. */
    @RolesAllowed({"admin", "editor"})
    @DELETE
    @Path("{id}")
    public void delete(@PathParam("id") long id, @HeaderParam(HttpHeaders.IF_MATCH) String ifMatch) {
        terms.delete(caller.viewer(), id, ApiParams.version(ifMatch));
    }
}

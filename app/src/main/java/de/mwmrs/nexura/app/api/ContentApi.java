package de.mwmrs.nexura.app.api;

import de.mwmrs.nexura.core.content.ContentStatus;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.content.Visibility;
import de.mwmrs.nexura.core.editing.AclEntry;
import de.mwmrs.nexura.core.editing.AclGrant;
import de.mwmrs.nexura.core.editing.Autosave;
import de.mwmrs.nexura.core.editing.AutosaveInput;
import de.mwmrs.nexura.core.editing.ContentAcls;
import de.mwmrs.nexura.core.editing.ContentDetail;
import de.mwmrs.nexura.core.editing.ContentEditor;
import de.mwmrs.nexura.core.editing.ContentInput;
import de.mwmrs.nexura.core.editing.ContentList;
import de.mwmrs.nexura.core.editing.ContentQuery;
import de.mwmrs.nexura.core.editing.InvalidInputException;
import de.mwmrs.nexura.core.editing.PreviewLink;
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
import java.util.List;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.jboss.resteasy.reactive.RestResponse;

/**
 * Posts and pages for the admin (SPEC §14). Object permissions are decided in
 * {@link ContentEditor} through {@code AccessControl}; this resource only maps HTTP. Changes
 * need the current version as {@code If-Match} (from the {@code ETag}): missing → 428,
 * outdated → 409.
 */
@Path("/api/v1/contents")
@RolesAllowed({"admin", "editor", "author", "contributor"})
@Produces(MediaType.APPLICATION_JSON)
public class ContentApi {

    private final ContentEditor editor;
    private final Caller caller;

    ContentApi(ContentEditor editor, Caller caller) {
        this.editor = editor;
        this.caller = caller;
    }

    /** Content the viewer may see here: live and readable, or editable. Trash only with {@code status=trash}. */
    @GET
    public ContentList list(
            @QueryParam("type") @Parameter(schema = @Schema(type = SchemaType.STRING, enumeration = {"post", "page"}))
            String type,
            @QueryParam("status") @Parameter(schema = @Schema(type = SchemaType.STRING,
                    enumeration = {"draft", "pending", "scheduled", "published", "trash"})) String status,
            @QueryParam("visibility") @Parameter(schema = @Schema(type = SchemaType.STRING,
                    enumeration = {"public", "members", "restricted"})) String visibility,
            @QueryParam("author") Long author,
            @QueryParam("term") Long term,
            @QueryParam("q") String search,
            @QueryParam("sort") @DefaultValue("updatedAt") @Parameter(schema = @Schema(type = SchemaType.STRING,
                    enumeration = {"updatedAt", "publishedAt", "title"})) String sort,
            @QueryParam("dir") @DefaultValue("desc") @Parameter(schema = @Schema(type = SchemaType.STRING,
                    enumeration = {"asc", "desc"})) String dir,
            @QueryParam("page") @DefaultValue("1") int page,
            @QueryParam("size") @DefaultValue("20") int size) {
        ContentQuery.Sort sortField = switch (sort) {
            case "updatedAt" -> ContentQuery.Sort.UPDATED_AT;
            case "publishedAt" -> ContentQuery.Sort.PUBLISHED_AT;
            case "title" -> ContentQuery.Sort.TITLE;
            default -> throw new InvalidInputException("sort", "must be updatedAt, publishedAt or title");
        };
        if (!dir.equals("asc") && !dir.equals("desc")) {
            throw new InvalidInputException("dir", "must be asc or desc");
        }
        return editor.list(caller.viewer(), new ContentQuery(ApiParams.parse(ContentType.class, type, "type"),
                ApiParams.parse(ContentStatus.class, status, "status"),
                ApiParams.parse(Visibility.class, visibility, "visibility"),
                author, term, search, sortField, dir.equals("desc"), page, size));
    }

    @Consumes(MediaType.APPLICATION_JSON)
    @POST
    public RestResponse<ContentDetail> create(ContentInput input) {
        ContentDetail created = editor.create(caller.viewer(), ApiParams.required(input));
        return RestResponse.ResponseBuilder.<ContentDetail>created(URI.create("/api/v1/contents/" + created.id()))
                .entity(created)
                .tag(ApiParams.tag(created.version()))
                .build();
    }

    @GET
    @Path("{id}")
    public RestResponse<ContentDetail> get(@PathParam("id") long id) {
        return withTag(editor.get(caller.viewer(), id));
    }

    /** Replaces all editable fields and discards the caller's autosave. */
    @Consumes(MediaType.APPLICATION_JSON)
    @PUT
    @Path("{id}")
    public RestResponse<ContentDetail> update(@PathParam("id") long id,
            @HeaderParam(HttpHeaders.IF_MATCH) String ifMatch, ContentInput input) {
        return withTag(editor.update(caller.viewer(), id, ApiParams.version(ifMatch), ApiParams.required(input),
                caller.client()));
    }

    /** Moves the content to the trash; {@code permanent=true} deletes trashed content for good (admins only). */
    @DELETE
    @Path("{id}")
    public void delete(@PathParam("id") long id, @HeaderParam(HttpHeaders.IF_MATCH) String ifMatch,
            @QueryParam("permanent") @DefaultValue("false") boolean permanent) {
        if (permanent) {
            editor.deletePermanently(caller.viewer(), id, ApiParams.version(ifMatch), caller.client());
        } else {
            editor.trash(caller.viewer(), id, ApiParams.version(ifMatch));
        }
    }

    /** Takes the content out of the trash as a draft. */
    @POST
    @Path("{id}/restore")
    public RestResponse<ContentDetail> restore(@PathParam("id") long id,
            @HeaderParam(HttpHeaders.IF_MATCH) String ifMatch) {
        return withTag(editor.restore(caller.viewer(), id, ApiParams.version(ifMatch)));
    }

    @GET
    @Path("{id}/acl")
    public RestResponse<List<AclGrant>> acl(@PathParam("id") long id) {
        return withTag(editor.acl(caller.viewer(), id));
    }

    /** Replaces the ACL (admins and the owner only); answers with the new content version as ETag. */
    @Consumes(MediaType.APPLICATION_JSON)
    @PUT
    @Path("{id}/acl")
    public RestResponse<List<AclGrant>> replaceAcl(@PathParam("id") long id,
            @HeaderParam(HttpHeaders.IF_MATCH) String ifMatch, List<AclEntry> entries) {
        return withTag(editor.replaceAcl(caller.viewer(), id, ApiParams.version(ifMatch), entries, caller.client()));
    }

    /** The caller's autosaved state; 204 if there is none. */
    @GET
    @Path("{id}/autosave")
    public RestResponse<Autosave> autosave(@PathParam("id") long id) {
        return editor.autosave(caller.viewer(), id)
                .map(RestResponse::ok)
                .orElseGet(RestResponse::noContent);
    }

    @Consumes(MediaType.APPLICATION_JSON)
    @PUT
    @Path("{id}/autosave")
    public Autosave saveAutosave(@PathParam("id") long id, AutosaveInput input) {
        return editor.saveAutosave(caller.viewer(), id, ApiParams.required(input));
    }

    @DELETE
    @Path("{id}/autosave")
    public void deleteAutosave(@PathParam("id") long id) {
        editor.deleteAutosave(caller.viewer(), id);
    }

    /**
     * A short-lived preview address for the caller: it shows the caller's autosave (otherwise the
     * stored content) and works only in the caller's session.
     */
    @POST
    @Path("{id}/preview-token")
    public PreviewLink previewToken(@PathParam("id") long id) {
        return editor.previewToken(caller.viewer(), id);
    }

    private static RestResponse<ContentDetail> withTag(ContentDetail detail) {
        return ApiParams.withTag(detail, detail.version());
    }

    private static RestResponse<List<AclGrant>> withTag(ContentAcls acls) {
        return ApiParams.withTag(acls.entries(), acls.version());
    }
}

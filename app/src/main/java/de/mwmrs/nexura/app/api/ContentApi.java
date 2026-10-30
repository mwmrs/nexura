package de.mwmrs.nexura.app.api;

import de.mwmrs.nexura.app.site.ViewerResolver;
import de.mwmrs.nexura.app.web.ClientAddress;
import de.mwmrs.nexura.core.auth.Client;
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
import de.mwmrs.nexura.core.editing.StaleVersionException;
import io.vertx.ext.web.RoutingContext;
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
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.EntityTag;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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

    private static final Pattern VERSION_TAG = Pattern.compile("^(?:W/)?\"(\\d{1,18})\"$");

    private final ContentEditor editor;
    private final ViewerResolver viewers;
    private final ClientAddress clientAddress;
    private final RoutingContext routing;

    ContentApi(ContentEditor editor, ViewerResolver viewers, ClientAddress clientAddress, RoutingContext routing) {
        this.editor = editor;
        this.viewers = viewers;
        this.clientAddress = clientAddress;
        this.routing = routing;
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
        return editor.list(viewers.viewer(), new ContentQuery(parse(ContentType.class, type, "type"),
                parse(ContentStatus.class, status, "status"), parse(Visibility.class, visibility, "visibility"),
                author, term, search, sortField, dir.equals("desc"), page, size));
    }

    @Consumes(MediaType.APPLICATION_JSON)
    @POST
    public RestResponse<ContentDetail> create(ContentInput input) {
        ContentDetail created = editor.create(viewers.viewer(), required(input));
        return RestResponse.ResponseBuilder.<ContentDetail>created(URI.create("/api/v1/contents/" + created.id()))
                .entity(created)
                .tag(tag(created.version()))
                .build();
    }

    @GET
    @Path("{id}")
    public RestResponse<ContentDetail> get(@PathParam("id") long id) {
        return withTag(editor.get(viewers.viewer(), id));
    }

    /** Replaces all editable fields and discards the caller's autosave. */
    @Consumes(MediaType.APPLICATION_JSON)
    @PUT
    @Path("{id}")
    public RestResponse<ContentDetail> update(@PathParam("id") long id,
            @HeaderParam(HttpHeaders.IF_MATCH) String ifMatch, ContentInput input) {
        return withTag(editor.update(viewers.viewer(), id, version(ifMatch), required(input), client()));
    }

    /** Moves the content to the trash; {@code permanent=true} deletes trashed content for good (admins only). */
    @DELETE
    @Path("{id}")
    public void delete(@PathParam("id") long id, @HeaderParam(HttpHeaders.IF_MATCH) String ifMatch,
            @QueryParam("permanent") @DefaultValue("false") boolean permanent) {
        if (permanent) {
            editor.deletePermanently(viewers.viewer(), id, version(ifMatch), client());
        } else {
            editor.trash(viewers.viewer(), id, version(ifMatch));
        }
    }

    /** Takes the content out of the trash as a draft. */
    @POST
    @Path("{id}/restore")
    public RestResponse<ContentDetail> restore(@PathParam("id") long id,
            @HeaderParam(HttpHeaders.IF_MATCH) String ifMatch) {
        return withTag(editor.restore(viewers.viewer(), id, version(ifMatch)));
    }

    @GET
    @Path("{id}/acl")
    public RestResponse<List<AclGrant>> acl(@PathParam("id") long id) {
        return withTag(editor.acl(viewers.viewer(), id));
    }

    /** Replaces the ACL (admins and the owner only); answers with the new content version as ETag. */
    @Consumes(MediaType.APPLICATION_JSON)
    @PUT
    @Path("{id}/acl")
    public RestResponse<List<AclGrant>> replaceAcl(@PathParam("id") long id,
            @HeaderParam(HttpHeaders.IF_MATCH) String ifMatch, List<AclEntry> entries) {
        return withTag(editor.replaceAcl(viewers.viewer(), id, version(ifMatch), entries, client()));
    }

    /** The caller's autosaved state; 204 if there is none. */
    @GET
    @Path("{id}/autosave")
    public RestResponse<Autosave> autosave(@PathParam("id") long id) {
        return editor.autosave(viewers.viewer(), id)
                .map(RestResponse::ok)
                .orElseGet(RestResponse::noContent);
    }

    @Consumes(MediaType.APPLICATION_JSON)
    @PUT
    @Path("{id}/autosave")
    public Autosave saveAutosave(@PathParam("id") long id, AutosaveInput input) {
        if (input == null) {
            throw new InvalidInputException("body", "is required");
        }
        return editor.saveAutosave(viewers.viewer(), id, input);
    }

    @DELETE
    @Path("{id}/autosave")
    public void deleteAutosave(@PathParam("id") long id) {
        editor.deleteAutosave(viewers.viewer(), id);
    }

    private Client client() {
        return new Client(clientAddress.of(routing.request()), routing.request().getHeader("User-Agent"));
    }

    private static ContentInput required(ContentInput input) {
        if (input == null) {
            throw new InvalidInputException("body", "is required");
        }
        return input;
    }

    /** The version from {@code If-Match}: missing → 428; anything but a version tag cannot match → 409. */
    private static long version(String ifMatch) {
        if (ifMatch == null || ifMatch.isBlank()) {
            throw new WebApplicationException(Response.status(428, "Precondition Required").build());
        }
        Matcher matcher = VERSION_TAG.matcher(ifMatch.strip());
        if (!matcher.matches()) {
            throw new StaleVersionException();
        }
        return Long.parseLong(matcher.group(1));
    }

    private static EntityTag tag(long version) {
        return new EntityTag(Long.toString(version));
    }

    private static RestResponse<ContentDetail> withTag(ContentDetail detail) {
        return RestResponse.ResponseBuilder.ok(detail).tag(tag(detail.version())).build();
    }

    private static RestResponse<List<AclGrant>> withTag(ContentAcls acls) {
        return RestResponse.ResponseBuilder.ok(acls.entries()).tag(tag(acls.version())).build();
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String value, String field) {
        if (value == null || value.isBlank()) {
            return null;
        }
        for (E constant : type.getEnumConstants()) {
            if (constant.name().toLowerCase(Locale.ROOT).equals(value)) {
                return constant;
            }
        }
        throw new InvalidInputException(field, "has an unknown value");
    }
}

package de.mwmrs.nexura.app.api;

import de.mwmrs.nexura.core.admin.AiAllowedInput;
import de.mwmrs.nexura.core.admin.AiAllowedResult;
import de.mwmrs.nexura.core.admin.AltSuggestion;
import de.mwmrs.nexura.core.admin.AltTexts;
import de.mwmrs.nexura.core.admin.MediaDetail;
import de.mwmrs.nexura.core.admin.MediaFilter;
import de.mwmrs.nexura.core.admin.MediaInput;
import de.mwmrs.nexura.core.admin.MediaList;
import de.mwmrs.nexura.core.admin.MediaManager;
import de.mwmrs.nexura.core.admin.MediaUpload;
import de.mwmrs.nexura.core.admin.MediaUsage;
import de.mwmrs.nexura.core.admin.UploadResult;
import de.mwmrs.nexura.core.editing.InvalidInputException;
import de.mwmrs.nexura.core.media.MediaKind;
import de.mwmrs.nexura.core.media.MediaVisibility;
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
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.util.UUID;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.jboss.resteasy.reactive.RestForm;
import org.jboss.resteasy.reactive.RestResponse;
import org.jboss.resteasy.reactive.multipart.FileUpload;

/**
 * The media library (SPEC §11, §14). Everyone in the admin reads it, authors and above upload,
 * admins and editors delete (SPEC §6.1). Changes need the current version as {@code If-Match}.
 * The files themselves are delivered under {@code /media/…}, not here.
 */
@Path("/api/v1/media")
@RolesAllowed({"admin", "editor", "author", "contributor"})
@Produces(MediaType.APPLICATION_JSON)
public class MediaApi {

    private final MediaManager media;
    private final AltTexts altTexts;
    private final Caller caller;

    MediaApi(MediaManager media, AltTexts altTexts, Caller caller) {
        this.media = media;
        this.altTexts = altTexts;
        this.caller = caller;
    }

    @GET
    public MediaList list(
            @QueryParam("kind") @Parameter(schema = @Schema(type = SchemaType.STRING,
                    enumeration = {"image", "audio", "video", "pdf"})) String kind,
            @QueryParam("visibility") @Parameter(schema = @Schema(type = SchemaType.STRING,
                    enumeration = {"public", "protected"})) String visibility,
            @QueryParam("q") String search,
            @QueryParam("aiAllowed") @Parameter(schema = @Schema(type = SchemaType.BOOLEAN)) String aiAllowed,
            @QueryParam("altAi") @Parameter(schema = @Schema(type = SchemaType.BOOLEAN)) String altAi,
            @QueryParam("altMissing") @Parameter(schema = @Schema(type = SchemaType.BOOLEAN)) String altMissing,
            @QueryParam("stock") @Parameter(schema = @Schema(type = SchemaType.BOOLEAN)) String stock,
            @QueryParam("page") @DefaultValue("1") int page,
            @QueryParam("size") @DefaultValue("50") int size) {
        return media.list(caller.viewer(), filter(kind, visibility, search, aiAllowed, altAi, altMissing, stock),
                page, size);
    }

    /**
     * Allows or forbids sending images to the AI provider (#101), for the media in {@code ids} or,
     * with {@code all}, for every image the same query parameters as the list select. Neither the
     * version nor anything visitors see changes, so no {@code If-Match}.
     */
    @RolesAllowed({"admin", "editor"})
    @Consumes(MediaType.APPLICATION_JSON)
    @PUT
    @Path("ai-allowed")
    public AiAllowedResult setAiAllowed(
            @QueryParam("kind") @Parameter(schema = @Schema(type = SchemaType.STRING,
                    enumeration = {"image", "audio", "video", "pdf"})) String kind,
            @QueryParam("visibility") @Parameter(schema = @Schema(type = SchemaType.STRING,
                    enumeration = {"public", "protected"})) String visibility,
            @QueryParam("q") String search,
            @QueryParam("aiAllowed") @Parameter(schema = @Schema(type = SchemaType.BOOLEAN)) String aiAllowed,
            @QueryParam("altAi") @Parameter(schema = @Schema(type = SchemaType.BOOLEAN)) String altAi,
            @QueryParam("altMissing") @Parameter(schema = @Schema(type = SchemaType.BOOLEAN)) String altMissing,
            @QueryParam("stock") @Parameter(schema = @Schema(type = SchemaType.BOOLEAN)) String stock,
            AiAllowedInput input) {
        return media.setAiAllowed(caller.viewer(),
                filter(kind, visibility, search, aiAllowed, altAi, altMissing, stock), ApiParams.required(input));
    }

    private static MediaFilter filter(String kind, String visibility, String search, String aiAllowed,
            String altAi, String altMissing, String stock) {
        return new MediaFilter(ApiParams.parse(MediaKind.class, kind, "kind"),
                ApiParams.parse(MediaVisibility.class, visibility, "visibility"), search,
                ApiParams.bool(aiAllowed, "aiAllowed"), ApiParams.bool(altAi, "altAi"),
                ApiParams.bool(altMissing, "altMissing"), ApiParams.bool(stock, "stock"));
    }

    /**
     * Uploads an image, audio, video or PDF file (see MediaFormat); images are re-encoded. 201 for a new medium, 200 with
     * the existing one if the same file is already in the library for the caller.
     */
    @RolesAllowed({"admin", "editor", "author"})
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @APIResponse(responseCode = "201", description = "A new medium",
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(implementation = MediaDetail.class)))
    @APIResponse(responseCode = "200", description = "The same file, already in the caller's library",
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(implementation = MediaDetail.class)))
    @POST
    public RestResponse<MediaDetail> upload(
            @RestForm("file") FileUpload file,
            @RestForm("alt") String alt,
            @RestForm("caption") String caption,
            @RestForm("visibility") @Schema(enumeration = {"public", "protected"}) String visibility) {
        if (file == null) {
            throw new InvalidInputException("file", "is required");
        }
        byte[] data;
        try {
            data = Files.readAllBytes(file.uploadedFile());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        UploadResult result = media.upload(caller.viewer(), caller.client(), new MediaUpload(data, file.fileName(),
                alt, caption, ApiParams.parse(MediaVisibility.class, visibility, "visibility")));
        return response(result);
    }

    /** 201 with the location of a new medium, 200 for an existing one. */
    static RestResponse<MediaDetail> response(UploadResult result) {
        MediaDetail detail = result.media();
        if (!result.created()) {
            return ApiParams.withTag(detail, detail.version());
        }
        return RestResponse.ResponseBuilder.<MediaDetail>created(URI.create("/api/v1/media/" + detail.id()))
                .entity(detail)
                .tag(ApiParams.tag(detail.version()))
                .build();
    }

    @GET
    @Path("{id}")
    public RestResponse<MediaDetail> get(@PathParam("id") UUID id) {
        MediaDetail detail = media.get(caller.viewer(), id);
        return ApiParams.withTag(detail, detail.version());
    }

    /** The content that refers to the medium; content the caller may not see is only counted. */
    @GET
    @Path("{id}/usage")
    public MediaUsage usage(@PathParam("id") UUID id) {
        return media.usage(caller.viewer(), id);
    }

    /** Replaces alt text, caption and visibility; authors change only their own media. */
    @RolesAllowed({"admin", "editor", "author"})
    @Consumes(MediaType.APPLICATION_JSON)
    @PUT
    @Path("{id}")
    public RestResponse<MediaDetail> update(@PathParam("id") UUID id,
            @HeaderParam(HttpHeaders.IF_MATCH) String ifMatch, MediaInput input) {
        MediaDetail detail = media.update(caller.viewer(), id, ApiParams.version(ifMatch), ApiParams.required(input));
        return ApiParams.withTag(detail, detail.version());
    }

    /**
     * Asks the AI for an alt text (#101). Nothing is saved: the admin takes the text over with
     * {@code PUT} and {@code altAi: true}. 409 if the AI may not describe the medium, 502 if the
     * provider fails, 503 with {@code Retry-After} while it limits the rate.
     */
    @RolesAllowed("admin")
    @POST
    @Path("{id}/alt-suggestion")
    public AltSuggestion suggestAlt(@PathParam("id") UUID id) {
        return altTexts.suggest(caller.viewer(), id);
    }

    /** Deletes softly; refused with 409 while content refers to the medium. */
    @RolesAllowed({"admin", "editor"})
    @DELETE
    @Path("{id}")
    public void delete(@PathParam("id") UUID id, @HeaderParam(HttpHeaders.IF_MATCH) String ifMatch) {
        media.delete(caller.viewer(), caller.client(), id, ApiParams.version(ifMatch));
    }
}

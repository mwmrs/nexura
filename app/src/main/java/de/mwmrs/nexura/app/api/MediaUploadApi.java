package de.mwmrs.nexura.app.api;

import de.mwmrs.nexura.core.admin.MediaDetail;
import de.mwmrs.nexura.core.admin.MediaUploads;
import de.mwmrs.nexura.core.admin.UploadResult;
import de.mwmrs.nexura.core.admin.UploadStart;
import de.mwmrs.nexura.core.admin.UploadStarted;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.io.InputStream;
import java.util.UUID;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.jboss.resteasy.reactive.RestResponse;

/**
 * Uploads of audio and video files in parts (SPEC §11, §14): announce, send the parts, complete.
 * Only the caller who announced an upload can continue it. Unfinished uploads expire.
 */
@Path("/api/v1/media/uploads")
@RolesAllowed({"admin", "editor", "author"})
@Produces(MediaType.APPLICATION_JSON)
public class MediaUploadApi {

    private final MediaUploads uploads;
    private final Caller caller;

    MediaUploadApi(MediaUploads uploads, Caller caller) {
        this.uploads = uploads;
        this.caller = caller;
    }

    /** Announces a file with its size; 429 at the upload limit or with too many unfinished uploads. */
    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "201", description = "Waits for the parts",
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(implementation = UploadStarted.class)))
    public RestResponse<UploadStarted> start(UploadStart input) {
        return RestResponse.status(RestResponse.Status.CREATED,
                uploads.start(caller.viewer(), caller.client(), ApiParams.required(input)));
    }

    /**
     * Stores a part, numbered from 1; the first one must arrive first, because it decides the file
     * type. Sending a part again replaces it.
     */
    @PUT
    @Path("{id}/parts/{number}")
    @Consumes(MediaType.APPLICATION_OCTET_STREAM)
    @RequestBody(required = true, content = @Content(mediaType = MediaType.APPLICATION_OCTET_STREAM,
            schema = @Schema(type = SchemaType.STRING, format = "binary")))
    @APIResponse(responseCode = "204", description = "Stored")
    public void putPart(@PathParam("id") UUID id, @PathParam("number") int number, InputStream body) {
        uploads.putPart(caller.viewer(), caller.client(), id, number, body);
    }

    /**
     * Turns the parts into a medium. 201 for a new one, 200 with the existing one if the file is
     * already in the caller's library or the upload was completed before; 503 while it is being
     * completed.
     */
    @POST
    @Path("{id}/complete")
    @APIResponse(responseCode = "201", description = "A new medium",
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(implementation = MediaDetail.class)))
    @APIResponse(responseCode = "200", description = "The same file, already in the caller's library",
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(implementation = MediaDetail.class)))
    public RestResponse<MediaDetail> complete(@PathParam("id") UUID id) {
        UploadResult result = uploads.complete(caller.viewer(), caller.client(), id);
        return MediaApi.response(result);
    }

    /** Discards an unfinished upload. */
    @DELETE
    @Path("{id}")
    public void abort(@PathParam("id") UUID id) {
        uploads.abort(caller.viewer(), id);
    }
}

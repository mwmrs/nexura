package de.mwmrs.nexura.app.site;

import de.mwmrs.nexura.core.media.ByteRange;
import de.mwmrs.nexura.core.media.MediaBusyException;
import de.mwmrs.nexura.core.media.MediaDelivery;
import de.mwmrs.nexura.core.media.MediaFormat;
import io.vertx.ext.web.RoutingContext;
import jakarta.annotation.security.PermitAll;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.EntityTag;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Request;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.StreamingOutput;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

/**
 * Media delivery {@code /media/{publicId}/{variant}} (SPEC §8.1, §11). Who may fetch what is
 * decided in {@link MediaDelivery}; anything not delivered is an empty 404. Public files are
 * cached for good (the URL of a file never changes), protected ones never. PDFs are always
 * downloaded and sandboxed, so that a crafted PDF cannot run in the site's origin.
 * Audio and video are sandboxed too and support {@code Range} requests.
 */
@Path("media")
@PermitAll
public class MediaResource {

    static final String IMMUTABLE = "public, max-age=31536000, immutable";

    private final MediaDelivery delivery;
    private final ViewerResolver viewers;

    @Context
    Request request;

    @Context
    HttpHeaders headers;

    @Inject
    RoutingContext routing;

    MediaResource(MediaDelivery delivery, ViewerResolver viewers) {
        this.delivery = delivery;
        this.viewers = viewers;
    }

    @GET
    @Path("{publicId}/{variant}")
    public Response file(@PathParam("publicId") String publicId, @PathParam("variant") String variant) {
        Optional<MediaDelivery.File> file;
        try {
            file = parse(publicId).flatMap(id -> delivery.file(viewers.viewer(), id, variant));
        } catch (MediaBusyException e) {
            return busy();
        }
        if (file.isEmpty()) {
            return missing();
        }
        MediaDelivery.File found = file.get();
        if (found.isStreamed()) {
            return streamed(found);
        }
        EntityTag tag = new EntityTag(found.etag());
        Response.ResponseBuilder notModified = request.evaluatePreconditions(tag);
        Response.ResponseBuilder response = notModified != null ? notModified
                : Response.ok(found.data(), found.format().mimeType());
        response.tag(tag).header(HttpHeaders.CACHE_CONTROL, found.shareable() ? IMMUTABLE : SiteResponses.NO_STORE);
        if (found.format() == MediaFormat.PDF) {
            response.header("Content-Disposition", attachment(found.filename()))
                    .header("Content-Security-Policy", "sandbox");
        }
        return response.build();
    }

    /**
     * Audio and video: a single {@code Range} is answered from memory with at most
     * {@link MediaDelivery#MAX_PART} bytes, so that a paused player occupies neither a thread nor
     * a connection to the bucket. Access was checked for this very request.
     */
    private Response streamed(MediaDelivery.File file) {
        EntityTag tag = new EntityTag(file.etag());
        Response.ResponseBuilder notModified = request.evaluatePreconditions(tag);
        if (notModified != null) {
            return playable(notModified, file, tag).build();
        }
        // If-Range with another tag (or a date) means: the client's copy is outdated, send everything.
        String ifRange = headers.getHeaderString("If-Range");
        boolean usable = ifRange == null || ifRange.strip().equals('"' + file.etag() + '"');
        boolean head = request.getMethod().equals("HEAD");
        ByteRange range = head || !usable ? new ByteRange.Whole()
                : ByteRange.parse(headers.getHeaderString("Range"), file.size(), MediaDelivery.MAX_PART);
        return switch (range) {
            case ByteRange.Unsatisfiable ignored -> Response.status(Response.Status.REQUESTED_RANGE_NOT_SATISFIABLE)
                    .header("Content-Range", "bytes */" + file.size())
                    .header(HttpHeaders.CACHE_CONTROL, SiteResponses.NO_STORE)
                    .build();
            case ByteRange.Part part -> delivery.part(file, part)
                    .map(data -> playable(Response.status(Response.Status.PARTIAL_CONTENT).entity(data)
                            .type(file.format().mimeType())
                            .header("Content-Range", part.contentRange(file.size())), file, tag).build())
                    .orElseGet(MediaResource::missing);
            case ByteRange.Whole ignored -> whole(file, tag, head);
        };
    }

    private Response whole(MediaDelivery.File file, EntityTag tag, boolean head) {
        if (head) {
            return playable(Response.ok().type(file.format().mimeType())
                    .header(HttpHeaders.CONTENT_LENGTH, file.size()), file, tag).build();
        }
        Runnable release;
        try {
            release = delivery.acquireStream();
        } catch (MediaBusyException e) {
            return busy();
        }
        // Also fires if the response fails before the body is written.
        routing.addEndHandler(result -> release.run());
        if (!delivery.exists(file)) {
            return missing();
        }
        StreamingOutput body = out -> delivery.copyTo(file, out);
        return playable(Response.ok(body, file.format().mimeType())
                .header(HttpHeaders.CONTENT_LENGTH, file.size()), file, tag).build();
    }

    private static Response.ResponseBuilder playable(Response.ResponseBuilder response, MediaDelivery.File file,
            EntityTag tag) {
        return response.tag(tag)
                .header(HttpHeaders.CACHE_CONTROL, file.shareable() ? IMMUTABLE : SiteResponses.NO_STORE)
                .header("Accept-Ranges", "bytes")
                .header("Content-Security-Policy", "sandbox");
    }

    private static Response busy() {
        return Response.status(Response.Status.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER, "5")
                .header(HttpHeaders.CACHE_CONTROL, SiteResponses.NO_STORE)
                .build();
    }

    private static Response missing() {
        return Response.status(Response.Status.NOT_FOUND)
                .header(HttpHeaders.CACHE_CONTROL, SiteResponses.NO_STORE)
                .build();
    }

    /** The URL carries the lower-case form only; anything else is no medium. */
    private static Optional<UUID> parse(String value) {
        try {
            UUID id = UUID.fromString(value);
            return id.toString().equals(value) ? Optional.of(id) : Optional.empty();
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** RFC 6266 with an ASCII fallback; the name is for display only. */
    static String attachment(String filename) {
        String ascii = filename.replaceAll("[^A-Za-z0-9._ -]", "_");
        String encoded = URLEncoder.encode(filename, StandardCharsets.UTF_8).replace("+", "%20");
        return "attachment; filename=\"" + ascii + "\"; filename*=UTF-8''" + encoded;
    }
}

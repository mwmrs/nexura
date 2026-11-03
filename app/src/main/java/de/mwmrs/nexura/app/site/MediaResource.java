package de.mwmrs.nexura.app.site;

import de.mwmrs.nexura.core.media.MediaBusyException;
import de.mwmrs.nexura.core.media.MediaDelivery;
import de.mwmrs.nexura.core.media.MediaFormat;
import jakarta.annotation.security.PermitAll;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.EntityTag;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Request;
import jakarta.ws.rs.core.Response;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

/**
 * Media delivery {@code /media/{publicId}/{variant}} (SPEC §8.1, §11). Who may fetch what is
 * decided in {@link MediaDelivery}; anything not delivered is an empty 404. Public files are
 * cached for good (the URL of a file never changes), protected ones never. PDFs are always
 * downloaded and sandboxed, so that a crafted PDF cannot run in the site's origin.
 */
@Path("media")
@PermitAll
public class MediaResource {

    static final String IMMUTABLE = "public, max-age=31536000, immutable";

    private final MediaDelivery delivery;
    private final ViewerResolver viewers;

    @Context
    Request request;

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
            return Response.status(Response.Status.SERVICE_UNAVAILABLE)
                    .header(HttpHeaders.RETRY_AFTER, "5")
                    .header(HttpHeaders.CACHE_CONTROL, SiteResponses.NO_STORE)
                    .build();
        }
        if (file.isEmpty()) {
            return Response.status(Response.Status.NOT_FOUND)
                    .header(HttpHeaders.CACHE_CONTROL, SiteResponses.NO_STORE)
                    .build();
        }
        MediaDelivery.File found = file.get();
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

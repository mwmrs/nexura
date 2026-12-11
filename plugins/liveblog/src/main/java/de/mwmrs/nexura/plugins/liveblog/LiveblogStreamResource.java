package de.mwmrs.nexura.plugins.liveblog;

import de.mwmrs.nexura.plugin.PluginSettings;
import de.mwmrs.nexura.plugin.PluginUser;
import de.mwmrs.nexura.plugin.Visitor;
import de.mwmrs.nexura.plugin.content.ContentAccess;
import io.quarkus.security.Authenticated;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.NotAuthorizedException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.sse.Sse;
import jakarta.ws.rs.sse.SseEventSink;

/**
 * The live stream of a liveblog (Server-Sent Events, SPEC §12) for signed-in readers; guests
 * reload the page. Access is checked when the stream opens, like reading the post: only live
 * posts with the format {@code liveblog} that the visitor may read, otherwise 404. The stream starts
 * after the change number {@code after} that the page showed, or after {@code Last-Event-ID} when
 * the browser reconnects. Too many open streams (in all or of this user): 429.
 */
@Path(Liveblog.STREAMS)
@Authenticated
public class LiveblogStreamResource {

    private final Visitor visitor;
    private final ContentAccess contents;
    private final PluginSettings pluginSettings;
    private final LiveblogHub hub;

    LiveblogStreamResource(Visitor visitor, ContentAccess contents, PluginSettings pluginSettings, LiveblogHub hub) {
        this.visitor = visitor;
        this.contents = contents;
        this.pluginSettings = pluginSettings;
        this.hub = hub;
    }

    @GET
    @Path("{contentId}")
    @Produces(MediaType.SERVER_SENT_EVENTS)
    public void stream(@PathParam("contentId") long contentId, @QueryParam("after") @DefaultValue("0") long after,
            @HeaderParam("Last-Event-ID") String lastEventId, @Context SseEventSink sink, @Context Sse sse) {
        PluginUser user = visitor.user().orElseThrow(() -> new NotAuthorizedException("Session"));
        contents.readable(contentId)
                .filter(content -> "post".equals(content.type()) && Liveblog.FORMAT.equals(content.format()))
                .orElseThrow(NotFoundException::new);
        long from = Math.max(0, resumeFrom(lastEventId, after));
        hub.open(contentId, user.id(), from, sink, sse, Liveblog.Settings.of(pluginSettings))
                .orElseThrow(() -> new ClientErrorException(429));
        hub.deliver(contentId);
    }

    /** The browser's {@code Last-Event-ID} when it reconnects, otherwise the page's number. */
    private static long resumeFrom(String lastEventId, long after) {
        if (lastEventId != null) {
            try {
                return Long.parseLong(lastEventId.strip());
            } catch (NumberFormatException e) {
                return after;
            }
        }
        return after;
    }
}

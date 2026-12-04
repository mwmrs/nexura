package de.mwmrs.nexura.app.web;

import de.mwmrs.nexura.core.admin.ActionForbiddenException;
import de.mwmrs.nexura.core.admin.AiProviderException;
import de.mwmrs.nexura.core.admin.AiRunStateException;
import de.mwmrs.nexura.core.admin.AiUnavailableException;
import de.mwmrs.nexura.core.admin.MediaInUseException;
import de.mwmrs.nexura.core.admin.UnknownRecordException;
import de.mwmrs.nexura.core.admin.UploadLimitException;
import de.mwmrs.nexura.core.ai.OpenRouterProtocol;
import de.mwmrs.nexura.core.editing.ContentForbiddenException;
import de.mwmrs.nexura.core.editing.ContentNotFoundException;
import de.mwmrs.nexura.core.editing.InvalidInputException;
import de.mwmrs.nexura.core.editing.StaleVersionException;
import de.mwmrs.nexura.core.media.MediaBusyException;
import de.mwmrs.nexura.core.render.InvalidDocumentException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import java.util.Locale;
import java.util.UUID;
import org.jboss.logging.Logger;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

/**
 * Maps exceptions to Problem Details without stack traces or messages. Unexpected errors are
 * logged with a correlation id; only the generic title leaves the server.
 */
public class ProblemExceptionMapper {

    private static final Logger LOG = Logger.getLogger(ProblemExceptionMapper.class);

    @ServerExceptionMapper
    public Response mapWebApplicationException(WebApplicationException e) {
        Response.StatusType status = e.getResponse().getStatusInfo();
        if (status.getStatusCode() >= 500) {
            return unexpected(e);
        }
        return problem(status.getStatusCode(), status.getReasonPhrase());
    }

    /** Restricted content answers exactly like missing content (SPEC §6.3). */
    @ServerExceptionMapper
    public Response mapNotFound(ContentNotFoundException e) {
        return problem(404, "Not Found");
    }

    @ServerExceptionMapper
    public Response mapForbidden(ContentForbiddenException e) {
        return problem(403, "Forbidden");
    }

    @ServerExceptionMapper
    public Response mapUnknownRecord(UnknownRecordException e) {
        return problem(404, "Not Found");
    }

    @ServerExceptionMapper
    public Response mapActionForbidden(ActionForbiddenException e) {
        return problem(403, "Forbidden");
    }

    /** An outdated version was edited (SPEC §5.4). */
    @ServerExceptionMapper
    public Response mapConflict(StaleVersionException e) {
        return problem(409, "Conflict");
    }

    /** Content still refers to the medium (SPEC §5.4). */
    @ServerExceptionMapper
    public Response mapMediaInUse(MediaInUseException e) {
        return Response.status(409).type(Problem.MEDIA_TYPE).entity(Problem.mediaInUse()).build();
    }

    /** The AI may not describe the medium (#101). */
    @ServerExceptionMapper
    public Response mapAiUnavailable(AiUnavailableException e) {
        return Response.status(409).type(Problem.MEDIA_TYPE)
                .entity(Problem.ai(e.reason().code(), 409, "AI unavailable"))
                .build();
    }

    /** A run cannot change to the asked state, e.g. a second one while one is open (#101). */
    @ServerExceptionMapper
    public Response mapAiRunState(AiRunStateException e) {
        return Response.status(409).type(Problem.MEDIA_TYPE)
                .entity(Problem.ai("run-state", 409, "AI run state"))
                .build();
    }

    /** The AI provider failed (#101): 503 with Retry-After while it limits the rate, otherwise 502. */
    @ServerExceptionMapper
    public Response mapAiProvider(AiProviderException e) {
        String reason = e.kind().name().toLowerCase(Locale.ROOT).replace('_', '-');
        if (e.kind() == OpenRouterProtocol.Kind.RATE_LIMITED) {
            return Response.status(503)
                    .header("Retry-After", Long.toString(e.retryAfter().map(d -> Math.max(1, d.toSeconds())).orElse(30L)))
                    .type(Problem.MEDIA_TYPE)
                    .entity(Problem.ai(reason, 503, "AI provider busy"))
                    .build();
        }
        return Response.status(502).type(Problem.MEDIA_TYPE)
                .entity(Problem.ai(reason, 502, "AI provider failed"))
                .build();
    }

    @ServerExceptionMapper
    public Response mapUploadLimit(UploadLimitException e) {
        return problem(429, "Too Many Requests");
    }

    @ServerExceptionMapper
    public Response mapMediaBusy(MediaBusyException e) {
        return Response.status(503)
                .header("Retry-After", "10")
                .type(Problem.MEDIA_TYPE)
                .entity(Problem.of(503, "Service Unavailable"))
                .build();
    }

    @ServerExceptionMapper
    public Response mapInvalidInput(InvalidInputException e) {
        return invalid(Problem.invalid(e.violations().stream()
                .map(v -> new Problem.FieldError(v.field(), v.message()))
                .toList()));
    }

    @ServerExceptionMapper
    public Response mapInvalidDocument(InvalidDocumentException e) {
        return invalid(Problem.invalid(e.errors().stream()
                .map(error -> new Problem.FieldError("body", error))
                .toList()));
    }

    @ServerExceptionMapper
    public Response mapUnexpected(Exception e) {
        return unexpected(e);
    }

    private static Response unexpected(Throwable e) {
        String errorId = UUID.randomUUID().toString();
        LOG.errorf(e, "Unhandled error %s", errorId);
        return problem(500, "Internal Server Error");
    }

    private static Response invalid(Problem problem) {
        return Response.status(422).type(Problem.MEDIA_TYPE).entity(problem).build();
    }

    private static Response problem(int status, String title) {
        return Response.status(status)
                .type(Problem.MEDIA_TYPE)
                .entity(Problem.of(status, title))
                .build();
    }
}

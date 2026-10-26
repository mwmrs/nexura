package de.mwmrs.nexura.app.web;

import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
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

    @ServerExceptionMapper
    public Response mapUnexpected(Exception e) {
        return unexpected(e);
    }

    private static Response unexpected(Throwable e) {
        String errorId = UUID.randomUUID().toString();
        LOG.errorf(e, "Unhandled error %s", errorId);
        return problem(500, "Internal Server Error");
    }

    private static Response problem(int status, String title) {
        return Response.status(status)
                .type(Problem.MEDIA_TYPE)
                .entity(Problem.of(status, title))
                .build();
    }
}

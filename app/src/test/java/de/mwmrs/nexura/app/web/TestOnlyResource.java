package de.mwmrs.nexura.app.web;

import jakarta.annotation.security.PermitAll;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;

/** Endpoints that exist only in tests. */
@Path("/test-only")
public class TestOnlyResource {

    @GET
    @Path("/failure")
    @PermitAll
    public String failure() {
        throw new IllegalStateException("internal detail jdbc:postgresql://secret");
    }

    /** Deliberately without an access annotation: must be denied. */
    @GET
    @Path("/unannotated")
    public String unannotated() {
        return "reachable";
    }
}

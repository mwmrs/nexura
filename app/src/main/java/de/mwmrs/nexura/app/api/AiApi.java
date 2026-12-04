package de.mwmrs.nexura.app.api;

import de.mwmrs.nexura.core.admin.AltTextRunState;
import de.mwmrs.nexura.core.admin.AltTextRuns;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/**
 * The background run for missing alt texts (#101, SPEC §11): state, start, pause, resume and
 * cancel. Admins only; every answer is the current state.
 */
@Path("/api/v1/ai/alt-text/run")
@RolesAllowed("admin")
@Produces(MediaType.APPLICATION_JSON)
public class AiApi {

    private final AltTextRuns runs;
    private final Caller caller;

    AiApi(AltTextRuns runs, Caller caller) {
        this.runs = runs;
        this.caller = caller;
    }

    @GET
    public AltTextRunState state() {
        return runs.state(caller.viewer());
    }

    /** Starts a run; 409 while one is open or without key and model. */
    @POST
    public AltTextRunState start() {
        return runs.start(caller.viewer(), caller.client());
    }

    @POST
    @Path("pause")
    public AltTextRunState pause() {
        return runs.pause(caller.viewer());
    }

    @POST
    @Path("resume")
    public AltTextRunState resume() {
        return runs.resume(caller.viewer());
    }

    @POST
    @Path("cancel")
    public AltTextRunState cancel() {
        return runs.cancel(caller.viewer());
    }
}

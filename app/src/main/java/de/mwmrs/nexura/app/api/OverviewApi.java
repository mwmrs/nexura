package de.mwmrs.nexura.app.api;

import de.mwmrs.nexura.core.admin.Overview;
import de.mwmrs.nexura.core.admin.OverviewStats;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/**
 * Figures of the admin overview (SPEC §15) for every editorial role. What the viewer may not see is
 * not counted; redirects only for admins and editors, accounts and the system only for admins.
 */
@Path("/api/v1/overview")
@RolesAllowed({"admin", "editor", "author", "contributor"})
@Produces(MediaType.APPLICATION_JSON)
public class OverviewApi {

    private final OverviewStats stats;
    private final Caller caller;

    OverviewApi(OverviewStats stats, Caller caller) {
        this.stats = stats;
        this.caller = caller;
    }

    @GET
    public Overview overview() {
        return stats.overview(caller.viewer());
    }
}

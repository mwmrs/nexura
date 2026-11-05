package de.mwmrs.nexura.app.api;

import de.mwmrs.nexura.core.admin.PluginDetail;
import de.mwmrs.nexura.core.admin.PluginInput;
import de.mwmrs.nexura.core.admin.PluginList;
import de.mwmrs.nexura.core.admin.PluginManager;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import org.jboss.resteasy.reactive.RestResponse;

/**
 * Plugin management (SPEC §12, §14), admins only. Enabling or disabling a plugin needs a fresh
 * re-authentication (403 {@code urn:nexura:problem:reauth-required} otherwise); settings are
 * validated against the plugin's schema (422 with {@code settings.<name>}). Endpoints of the
 * plugins themselves live below {@code /api/v1/plugins/{id}/…}.
 */
@Path("/api/v1/plugins")
@RolesAllowed("admin")
@Produces(MediaType.APPLICATION_JSON)
public class PluginApi {

    private final PluginManager plugins;
    private final Caller caller;

    PluginApi(PluginManager plugins, Caller caller) {
        this.plugins = plugins;
        this.caller = caller;
    }

    @GET
    public PluginList list() {
        return plugins.list(caller.session());
    }

    @GET
    @Path("{id}")
    public RestResponse<PluginDetail> get(@PathParam("id") String id) {
        PluginDetail plugin = plugins.get(caller.session(), id);
        return ApiParams.withTag(plugin, plugin.version());
    }

    /** Saves whether the plugin is enabled and its settings; both are always sent. */
    @Consumes(MediaType.APPLICATION_JSON)
    @PUT
    @Path("{id}")
    public RestResponse<PluginDetail> update(@PathParam("id") String id,
            @HeaderParam(HttpHeaders.IF_MATCH) String ifMatch, PluginInput input) {
        PluginDetail plugin = plugins.update(caller.session(), id, ApiParams.version(ifMatch),
                ApiParams.required(input), caller.client());
        return ApiParams.withTag(plugin, plugin.version());
    }
}

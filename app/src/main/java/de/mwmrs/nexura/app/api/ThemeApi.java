package de.mwmrs.nexura.app.api;

import de.mwmrs.nexura.core.admin.ThemeActivation;
import de.mwmrs.nexura.core.admin.ThemeDetail;
import de.mwmrs.nexura.core.admin.ThemeList;
import de.mwmrs.nexura.core.admin.ThemeManager;
import de.mwmrs.nexura.core.admin.ThemeSettingsInput;
import de.mwmrs.nexura.core.theme.ActiveTheme;
import de.mwmrs.nexura.core.theme.ThemeRegistry;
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
 * Themes (SPEC §10.4, §14). Every staff member reads the active theme (layout variants for the
 * editor, menu locations); listing, activating and the settings are for admins. Activating needs
 * a fresh re-authentication (403 {@code urn:nexura:problem:reauth-required} otherwise); settings
 * are validated against the theme's schema (422 with {@code settings.<name>}).
 */
@Path("/api/v1/themes")
@RolesAllowed({"admin", "editor", "author", "contributor"})
@Produces(MediaType.APPLICATION_JSON)
public class ThemeApi {

    private final ThemeRegistry themes;
    private final ThemeManager manager;
    private final Caller caller;

    ThemeApi(ThemeRegistry themes, ThemeManager manager, Caller caller) {
        this.themes = themes;
        this.manager = manager;
        this.caller = caller;
    }

    /** All built-in and installed themes, with errors for invalid ones. */
    @GET
    @RolesAllowed("admin")
    public ThemeList list() {
        return manager.list(caller.session());
    }

    /** Name, title and the layout variants per content type. */
    @GET
    @Path("active")
    public ActiveTheme active() {
        return ActiveTheme.of(themes.active());
    }

    /** Activates a valid theme (422 with {@code name} otherwise). */
    @Consumes(MediaType.APPLICATION_JSON)
    @PUT
    @Path("active")
    @RolesAllowed("admin")
    public ThemeDetail activate(ThemeActivation input) {
        return manager.activate(caller.session(), ApiParams.required(input), caller.client());
    }

    @GET
    @Path("{name}")
    @RolesAllowed("admin")
    public RestResponse<ThemeDetail> get(@PathParam("name") String name) {
        ThemeDetail theme = manager.get(caller.session(), name);
        return ApiParams.withTag(theme, theme.version());
    }

    /** Saves the settings of a theme, active or not; all settings are always sent. */
    @Consumes(MediaType.APPLICATION_JSON)
    @PUT
    @Path("{name}/settings")
    @RolesAllowed("admin")
    public RestResponse<ThemeDetail> updateSettings(@PathParam("name") String name,
            @HeaderParam(HttpHeaders.IF_MATCH) String ifMatch, ThemeSettingsInput input) {
        ThemeDetail theme = manager.updateSettings(caller.session(), name, ApiParams.version(ifMatch),
                ApiParams.required(input), caller.client());
        return ApiParams.withTag(theme, theme.version());
    }
}

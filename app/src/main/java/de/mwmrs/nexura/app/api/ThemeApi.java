package de.mwmrs.nexura.app.api;

import de.mwmrs.nexura.core.theme.ActiveTheme;
import de.mwmrs.nexura.core.theme.ThemeRegistry;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/** The active theme for the editor and the menus (SPEC §14 {@code themes}); choosing themes follows in M6. */
@Path("/api/v1/themes")
@RolesAllowed({"admin", "editor", "author", "contributor"})
@Produces(MediaType.APPLICATION_JSON)
public class ThemeApi {

    private final ThemeRegistry themes;

    ThemeApi(ThemeRegistry themes) {
        this.themes = themes;
    }

    /** Name, title and the layout variants per content type. */
    @GET
    @Path("active")
    public ActiveTheme active() {
        return ActiveTheme.of(themes.active());
    }
}

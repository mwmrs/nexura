package de.mwmrs.nexura.app.api;

import de.mwmrs.nexura.app.auth.SessionCookies;
import de.mwmrs.nexura.app.web.ClientAddress;
import de.mwmrs.nexura.core.admin.UserManager;
import de.mwmrs.nexura.core.ai.AiSettings;
import de.mwmrs.nexura.core.auth.AuthService;
import de.mwmrs.nexura.core.auth.Client;
import de.mwmrs.nexura.core.auth.CsrfTokens;
import de.mwmrs.nexura.core.auth.CurrentSession;
import de.mwmrs.nexura.core.config.NexuraConfig;
import de.mwmrs.nexura.core.content.Visibility;
import de.mwmrs.nexura.core.media.MediaVisibility;
import de.mwmrs.nexura.core.plugin.PluginPage;
import de.mwmrs.nexura.core.plugin.PluginStates;
import de.mwmrs.nexura.core.user.AppUser;
import de.mwmrs.nexura.core.user.UserService;
import io.quarkus.security.Authenticated;
import io.quarkus.security.identity.SecurityIdentity;
import io.vertx.ext.web.RoutingContext;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotAuthorizedException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.util.List;
import java.util.UUID;

/**
 * The signed-in user for the admin. Login, second factor and re-authentication stay on the
 * server-rendered pages ({@code /login?next=/admin/…}); the API only reports and ends the session.
 */
@Path("/api/v1/auth")
@Authenticated
@Produces(MediaType.APPLICATION_JSON)
public class AuthApi {

    /**
     * The current user, the token that state-changing API requests send as {@value ApiCsrfFilter#HEADER},
     * the admin pages of enabled plugins for the user's role, the public ID of the author
     * photo, the visibility of new content and uploads, and whether AI alt texts are set up (#101).
     */
    public record Me(@NotNull Long id, @NotNull String username, @NotNull String displayName, @NotNull String role,
            @NotNull String csrfToken, @NotNull List<PluginPage> pluginPages, UUID photoMediaId,
            @NotNull Visibility defaultVisibility, @NotNull MediaVisibility defaultMediaVisibility,
            @NotNull AiStatus ai) {
    }

    /** Only whether an OpenRouter key and a valid model are configured, never the values. */
    public record AiStatus(@NotNull Boolean key, @NotNull Boolean model) {
    }

    private final SecurityIdentity identity;
    private final UserService users;
    private final AuthService auth;
    private final CsrfTokens csrf;
    private final ClientAddress clientAddress;
    private final RoutingContext routing;
    private final PluginStates plugins;
    private final UserManager userManager;
    private final NexuraConfig config;
    private final AiSettings ai;

    AuthApi(SecurityIdentity identity, UserService users, AuthService auth, CsrfTokens csrf,
            ClientAddress clientAddress, RoutingContext routing, PluginStates plugins, UserManager userManager,
            NexuraConfig config, AiSettings ai) {
        this.config = config;
        this.ai = ai;
        this.plugins = plugins;
        this.userManager = userManager;
        this.identity = identity;
        this.users = users;
        this.auth = auth;
        this.csrf = csrf;
        this.clientAddress = clientAddress;
        this.routing = routing;
    }

    @GET
    @Path("me")
    public Me me() {
        CurrentSession session = session();
        AppUser user = users.findById(session.userId()).orElseThrow(() -> new NotAuthorizedException("Session"));
        List<PluginPage> pages = session.role().isStaff() ? plugins.adminPages(session.role()) : List.of();
        return new Me(user.id, user.username, user.displayName, session.role().code(),
                csrf.forSession(session.idHash()), pages, userManager.ownPhoto(session).mediaId(),
                Visibility.byDefault(config), MediaVisibility.byDefault(config),
                new AiStatus(ai.hasKey(), ai.hasModel()));
    }

    @POST
    @Path("logout")
    public Response logout() {
        auth.logout(session(), new Client(clientAddress.of(routing.request()), routing.request().getHeader("User-Agent")));
        return Response.noContent()
                .cookie(SessionCookies.clear(SessionCookies.SESSION))
                .header("Clear-Site-Data", SessionCookies.CLEAR_SITE_DATA)
                .build();
    }

    private CurrentSession session() {
        CurrentSession session = identity.getAttribute(CurrentSession.ATTRIBUTE);
        if (session == null) {
            throw new NotAuthorizedException("Session");
        }
        return session;
    }
}
